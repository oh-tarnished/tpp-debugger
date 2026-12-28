package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.LinkKey
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.engine.session.UdpConnector
import dev.tpp.link.CallFailed
import dev.tpp.link.Codec
import dev.tpp.link.Link
import dev.tpp.link.LinkException
import dev.tpp.link.LinkState
import dev.tpp.link.ServerStreamMethod
import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.LinkStatus
import dev.tpp.link.serve
import dev.tpp.link.udp.Udp
import dev.tpp.link.udp.UdpOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.test.assertTrue

/** A device in this process: a real Link peer over UDP on 127.0.0.1. */
class Device(
    val link: Link,
) {
    /** Whether it publishes. */
    @Volatile
    var publishes = true

    /** The time between two readings. */
    @Volatile
    var intervalMs = 200L

    /** Is called with each interval that it takes, before it answers. */
    @Volatile
    var onInterval: (Long) -> Unit = {}

    /** The calls that its handlers served. */
    val served = AtomicInteger()
}

private object Same : Codec<ByteArray> {
    override fun encode(value: ByteArray) = value

    override fun decode(bytes: ByteArray) = bytes
}

/** A publish may meet the end of its session: the next one goes in the next session. */
private suspend fun unlessLost(publish: suspend () -> Unit) {
    try {
        publish()
    } catch (lost: LinkException) {
        println("not published: $lost")
    }
}

/** The raw thermometer, as device.hpp of runtime-cpp has it: 0 ms is refused, every other interval is taken. */
suspend fun rawDevice(
    device: Device,
    scope: CoroutineScope,
) {
    val (topic, call) = RAW_THERMOMETER.topics.single() to RAW_THERMOMETER.calls.single()
    device.link.serve(call.channel, call.id) { request ->
        val asked = call.request.decode(request.payload)
        val ms = asked.fields.singleOrNull()?.value?.removeSuffix(" ms")?.toLong() ?: 0
        if (ms == 0L) throw CallFailed(LinkStatus.INVALID_ARGUMENT)
        device.served.incrementAndGet()
        device.intervalMs = ms
        device.onInterval(ms)
        request.payload
    }
    scope.launch {
        var sent = 0
        while (true) {
            if (device.publishes && device.link.state.value is LinkState.Open) {
                val reading = topic.request.encode(mapOf("centi_c" to "21.${50 + sent++ % 50}"))
                unlessLost { device.link.publish(topic.channel, topic.id, reading, acknowledged = true) }
            }
            delay(device.intervalMs.coerceIn(5, 200))
        }
    }
}

/** The starter service; [clamps] makes it take 0.09 s as 0.1 s, as the C device of the starter does. */
suspend fun protoDevice(
    device: Device,
    contract: Contract,
    scope: CoroutineScope,
    clamps: Boolean = false,
) {
    val topic = contract.topics.single()
    val configure = contract.calls.first { it.name == "ConfigureReporting" }
    val replay = contract.calls.first { it.name == "ReplayReadings" }
    val reading = mapOf("reading.centi_celsius" to "21.5", "reading.uptime" to "1.5")
    device.link.serve(configure.channel, configure.id) { request ->
        val asked = configure.request.decode(request.payload).fields.single().value.removeSuffix(" s").toBigDecimalOrNull()
        if (asked == null || asked > 60.toBigDecimal()) throw CallFailed(LinkStatus.INVALID_ARGUMENT)
        val low = asked < "0.1".toBigDecimal()
        if (low && !clamps) throw CallFailed(LinkStatus.INVALID_ARGUMENT)
        configure.reply.encode(mapOf("interval" to if (low) "0.1" else asked.toPlainString()))
    }
    device.link.serve(ServerStreamMethod(replay.id, replay.channel, Same, Same)) { request ->
        val count = replay.request.decode(request).fields.first { it.name == "count" }.value.toInt()
        if (count !in 1..60) throw CallFailed(LinkStatus.INVALID_ARGUMENT)
        List(count) { replay.reply.encode(reading) }.asFlow()
    }
    scope.launch {
        while (true) {
            if (device.link.state.value is LinkState.Open) unlessLost { device.link.publish(topic.channel, topic.id, topic.request.encode(reading)) }
            delay(100)
        }
    }
}

/** Two free ports. They are below the range from which the system gives ports to other programs, so nobody takes them meanwhile. */
private fun freePorts(): Pair<Int, Int> {
    fun one(): Int = generateSequence { Random.nextInt(20_000, 45_000) }.first { port -> runCatching { DatagramSocket(port).close() }.isSuccess }
    return one() to one()
}

/** Runs [test] with an open session over UDP to the device that [device] sets up. */
fun withDevice(
    contract: Contract,
    device: suspend (Device, CoroutineScope) -> Unit,
    deviceConfig: LinkConfig = contract.config,
    mustOpen: Boolean = true,
    key: LinkKey? = null,
    test: suspend (DebugSession, Device) -> Unit,
) = runBlocking {
    val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    val (phone, board) = freePorts()
    val link = Udp.connect("127.0.0.1:$phone", deviceConfig, scope, UdpOptions(local = InetSocketAddress("127.0.0.1", board)))
    val peer = Device(link)
    device(peer, scope)
    val target = Target("127.0.0.1:$board", "loopback", Carrier.UDP, localPort = phone)
    val session = DebugSession(target, contract, UdpConnector, scope, { System.nanoTime() / 1_000_000 }, key = key)
    try {
        withTimeout(90_000) {
            session.start()
            if (mustOpen) assertTrue(session.awaitOpen(20_000), "the session did not open")
            test(session, peer)
        }
    } finally {
        session.close()
        scope.cancel()
    }
}

/** Waits until [ready], at most [limitMs]. */
suspend fun eventually(
    what: String,
    limitMs: Long = 15_000,
    ready: () -> Boolean,
) {
    val end = System.nanoTime() + limitMs * 1_000_000
    while (!ready()) {
        assertTrue(System.nanoTime() < end, "still waiting for: $what")
        delay(20)
    }
}

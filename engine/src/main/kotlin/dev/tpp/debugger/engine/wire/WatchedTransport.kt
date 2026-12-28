package dev.tpp.debugger.engine.wire

import dev.tpp.link.DownReason
import dev.tpp.link.Transport
import dev.tpp.link.TransportEvent
import dev.tpp.link.core.TransportFacts
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.takeWhile

/** Which way something travelled, seen from the phone. */
enum class Way {
    /** From the device. */
    RECEIVED,

    /** To the device. */
    SENT,
}

/** Is told about everything that passes a [WatchedTransport]. The calls come from the coroutines of the link: be quick. */
interface WireWatcher {
    /** The connection is up; a unit holds [unitSize] bytes. */
    fun up(unitSize: Int)

    /** The connection ended; [reason] is what the transport says about it. */
    fun down(reason: String?)

    /**
     * One unit passed, or was [lost] on purpose. [inside] is what a sealed packet to the device holds; it is null for a
     * plain packet, and for a sealed one from the device, which is opened later.
     */
    fun unit(
        way: Way,
        bytes: ByteArray,
        lost: Boolean,
        inside: ByteArray? = null,
    )
}

/**
 * A transport of Link that shows every unit to [watcher] and lets [faults] get in the way. Link and the device cannot
 * tell it from the transport inside it, so it works with Bluetooth, UDP and any other one. A stream of bytes is cut into
 * its frames first, and the watcher sees what is in them. [explain] puts the reason of
 * an end into words. [insideOf] gives what a sealed packet holds that is about to be sent.
 */
class WatchedTransport(
    private val inner: Transport,
    private val watcher: WireWatcher,
    private val faults: Faults,
    private val explain: (DownReason) -> String = { it.toString() },
    private val insideOf: (ByteArray) -> ByteArray? = { null },
) : Transport {
    /** What reaches the one collector: an event of the transport, a cut that starts or ends, or the end. */
    private sealed interface Input {
        class Passed(
            val event: TransportEvent,
        ) : Input

        class Cut(
            val cut: Boolean,
        ) : Input

        data object End : Input
    }

    override val facts: TransportFacts = inner.facts
    private val pieces = if (inner.facts.boundaries) null else StreamPieces()

    override val events: Flow<TransportEvent> =
        flow {
            var unitSize = facts.mtu
            var connected = false // the transport inside
            var told = false // what Link was told
            val passed: Flow<Input> =
                flow {
                    inner.events.collect { emit(Input.Passed(it)) }
                    emit(Input.End)
                }
            merge(passed, faults.cuts.map { Input.Cut(it) }).takeWhile { it !is Input.End }.collect { input ->
                val event = (input as? Input.Passed)?.event
                when (event) {
                    is TransportEvent.Up -> {
                        pieces?.reset()
                        unitSize = event.unitSize
                        connected = true
                    }
                    is TransportEvent.UnitSize -> unitSize = event.size
                    is TransportEvent.Down -> connected = false
                    is TransportEvent.Received ->
                        if (pieces == null) receive(event, told)?.let { emit(it) } else pieces.take(event.bytes).forEach { piece -> receive(TransportEvent.Received(piece), told)?.let { emit(it) } }
                    null -> Unit
                }
                val now = connected && !faults.cut
                if (now != told) {
                    told = now
                    if (now) watcher.up(unitSize) else watcher.down(reasonOf(event))
                    emit(if (now) TransportEvent.Up(unitSize) else TransportEvent.Down((event as? TransportEvent.Down)?.reason))
                } else if (now && event is TransportEvent.UnitSize) {
                    emit(event)
                }
            }
        }

    private fun reasonOf(event: TransportEvent?): String? =
        if (event is TransportEvent.Down) event.reason?.let(explain) else "Cut on purpose"

    private suspend fun receive(
        event: TransportEvent.Received,
        told: Boolean,
    ): TransportEvent? {
        if (!told) return null
        if (faults.delayMs > 0) delay(faults.delayMs)
        val lost = faults.loses()
        packetIn(event.bytes)?.let { watcher.unit(Way.RECEIVED, it, lost) }
        return event.takeUnless { lost }
    }

    private fun packetIn(unit: ByteArray): ByteArray? = if (pieces == null) unit else unframed(unit)

    override suspend fun send(unit: ByteArray) {
        val packet = packetIn(unit) ?: return inner.send(unit)
        val inside = insideOf(packet)
        if (faults.cut) return
        if (faults.delayMs > 0) delay(faults.delayMs)
        val lost = faults.loses()
        watcher.unit(Way.SENT, packet, lost, inside)
        if (lost) return
        inner.send(unit)
        if (carriesMessage(inside ?: packet) && faults.takeTwice()) {
            watcher.unit(Way.SENT, packet, false, inside)
            inner.send(unit)
        }
    }

    override fun close(): Unit = inner.close()
}

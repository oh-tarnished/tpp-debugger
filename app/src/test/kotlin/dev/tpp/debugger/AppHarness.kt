package dev.tpp.debugger

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.link.CallFailed
import dev.tpp.link.Link
import dev.tpp.link.LinkException
import dev.tpp.link.LinkState
import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.LinkStatus
import dev.tpp.link.udp.Udp
import dev.tpp.link.udp.UdpOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import java.net.DatagramSocket
import java.net.InetSocketAddress
import kotlin.random.Random
import kotlin.test.assertTrue

/** Two free ports. They are below the range from which the system gives ports to other programs, so nobody takes them meanwhile. */
internal fun freePorts(): Pair<Int, Int> {
    fun one(): Int = generateSequence { Random.nextInt(20_000, 45_000) }.first { port -> runCatching { DatagramSocket(port).close() }.isSuccess }
    return one() to one()
}

/** Starts the whole app on a phone that is not there, with a real Link peer over UDP on this computer. */
abstract class AppHarness {
    /** Starts the real activity. */
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Stops the peer. */
    @After
    fun stop(): Unit = scope.cancel()

    /** Serves the thermometer until the test ends. */
    protected fun serveThermometer(
        phone: Int,
        board: Int,
        config: LinkConfig = RAW_THERMOMETER.config,
    ) = serve { Udp.connect("127.0.0.1:$phone", config, it, UdpOptions(local = InetSocketAddress("127.0.0.1", board))) }

    /** Serves the thermometer on the link that [connect] makes, until the test ends. */
    protected fun serve(connect: suspend (CoroutineScope) -> Link) = runBlocking {
        val link = connect(scope)
        val topic = RAW_THERMOMETER.topics.single()
        val call = RAW_THERMOMETER.calls.single()
        link.serve(call.channel, call.id) { request ->
            if (request.payload.size != 4 || request.payload.all { it == 0.toByte() }) throw CallFailed(LinkStatus.INVALID_ARGUMENT)
            request.payload
        }
        scope.launch {
            while (true) {
                try {
                    if (link.state.value is LinkState.Open) link.publish(topic.channel, topic.id, byteArrayOf(0x66, 8, 0, 0), acknowledged = true)
                } catch (lost: LinkException) {
                    println("not published: $lost")
                }
                delay(100)
            }
        }
    }

    /** Lets the screen move on. */
    protected fun settle() = rule.mainClock.advanceTimeBy(300)

    /** Waits until [text] is on the screen. */
    protected fun waitFor(text: String) {
        val end = System.nanoTime() + LIMIT_NS
        while (rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()) {
            assertTrue(System.nanoTime() < end, "never saw: $text")
            settle()
            Thread.sleep(50)
        }
    }

    /** Opens a place of the navigation bar, which shows only its icon until then. */
    protected fun open(place: String) {
        rule.onNodeWithContentDescription(place).performClick()
        settle()
    }

    /** Taps the last one, because a title may use the same words. */
    protected fun tapWhenThere(text: String) {
        waitFor(text)
        rule.onAllNodesWithText(text).onLast().performClick()
        settle()
    }

    private companion object {
        const val LIMIT_NS = 40_000_000_000L
    }
}

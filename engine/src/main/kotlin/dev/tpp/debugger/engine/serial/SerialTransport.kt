package dev.tpp.debugger.engine.serial

import dev.tpp.link.DownReason
import dev.tpp.link.Transport
import dev.tpp.link.TransportEvent
import dev.tpp.link.core.TransportFacts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The largest packet that goes out, as the serial driver of runtime-cpp has it. */
private const val UNIT_SIZE = 128
private const val STOP_WAIT_MS = 1000L

/** The board cannot be reached any more; [message] is what the system says. */
class CableGone(
    val message: String,
) : DownReason

/**
 * Link over a serial line (specification of Link, 4.4 and 4.5). The line keeps the order and nothing else, so Link puts
 * each packet into a frame and adds a check sum. The transport owns [port]: one coroutine in [scope] reads it, and closes
 * it at the end. When the board goes, the connection ends and does not come back: a new one needs a new port.
 */
class SerialTransport(
    private val port: SerialPort,
    scope: CoroutineScope,
) : Transport {
    private val inbox = Channel<TransportEvent>(Channel.UNLIMITED)
    private val stopped = CountDownLatch(1)

    @Volatile private var closed = false

    @Volatile private var gone = false

    override val facts: TransportFacts =
        TransportFacts(mtu = UNIT_SIZE, boundaries = false, integrity = false, ordered = true, reliable = false)

    override val events: Flow<TransportEvent> = inbox.receiveAsFlow()

    init {
        inbox.trySend(TransportEvent.Up(UNIT_SIZE))
        scope
            .launch(Dispatchers.IO) {
                try {
                    while (isActive && !closed) port.read().takeIf { it.isNotEmpty() }?.let { inbox.trySend(TransportEvent.Received(it)) }
                } catch (lost: IOException) {
                    gone = true
                    inbox.trySend(TransportEvent.Down(CableGone(lost.message ?: "the board is gone")))
                }
            }.invokeOnCompletion {
                // Here, so that it also happens when the scope ended before the reader began.
                port.close()
                stopped.countDown()
                // After a loss the stream stays, as Link wants it, until the link is closed.
                if (!gone) inbox.close()
            }
    }

    // A write that fails is a lost packet: Link sends again what matters, and the reader notices when the board is gone.
    override suspend fun send(unit: ByteArray) {
        check(!closed) { "the line is closed" }
        if (gone) return
        withContext(Dispatchers.IO) {
            try {
                port.write(unit)
            } catch (lost: IOException) {
                Unit
            }
        }
    }

    override fun close() {
        closed = true
        inbox.close()
        // The reader looks up a few times a second, and the port can be opened again only after it let it go.
        stopped.await(STOP_WAIT_MS, TimeUnit.MILLISECONDS)
    }
}

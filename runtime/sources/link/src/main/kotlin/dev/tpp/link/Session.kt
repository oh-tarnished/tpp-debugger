package dev.tpp.link

import dev.tpp.link.core.LinkEndpoint
import dev.tpp.link.core.LinkResult
import kotlinx.coroutines.channels.SendChannel
import java.util.concurrent.atomic.AtomicInteger

/** A unit of the core on its way to the transport, made in connection number [epoch] (see [Session.epoch]). */
internal class Outgoing(
    val epoch: Int,
    val bytes: ByteArray,
)

/**
 * The transport side of the owner: bytes in, the entry points of the core, the unit out. At most one unit is with the
 * sender coroutine at a time, and the core is asked for the next one (pollSend) only when the sender is idle, so a
 * slow transport holds the units in the core's slots, which is the backpressure of spec 6.7. Owner only.
 *
 * The session is up from an Up of the transport to the next Down, or to a fault, whichever comes first. Nothing is sent
 * while it is not up.
 */
internal class Session(
    private val core: LinkEndpoint,
    private val clock: LinkClock,
    private val fresh: FreshNonces,
    private val outbox: SendChannel<Outgoing>,
    mtuAtStart: Int,
) {
    private val connections = AtomicInteger()
    private var buffer = ByteArray(0)
    private var unitSize = mtuAtStart
    private var busy = false
    private var up = false

    /** True when the sender is idle and the last pollSend gave nothing: the core has nothing more to send. */
    var drained: Boolean = false
        private set

    /** Changes at every up, down and fault: a unit made in an earlier connection is not sent. Any thread reads it. */
    val epoch: Int get() = connections.get()

    /**
     * The transport is up with [size] as its unit size: the size goes to the core first (so that the HELLO is made for
     * it, and no session is there to lose), then the core is told. An Up while up ends the connection before it.
     * The result is INVALID_ARGUMENT, and the core stays down, for a size it refuses.
     */
    fun up(size: Int): LinkResult {
        if (up) down() // Q161
        val result = resize(size)
        if (result != LinkResult.OK) return result
        up = true
        connections.incrementAndGet()
        core.transportUp(fresh.next(), clock.nowMs())
        return LinkResult.OK
    }

    /** The transport went down. */
    fun down() {
        up = false
        connections.incrementAndGet()
        core.transportDown(clock.nowMs())
    }

    /** The unit size changed while up; the result is INVALID_ARGUMENT for a size the core refuses. */
    fun resize(size: Int): LinkResult {
        if (size == unitSize) return LinkResult.OK
        val result = core.setMtu(size, clock.nowMs())
        if (result == LinkResult.OK) unitSize = size
        return result
    }

    /** A unit arrived. */
    fun receive(unit: ByteArray) {
        core.receive(unit, clock.nowMs())
    }

    /** The timer: runs what is due. */
    fun tick() {
        core.tick(clock.nowMs())
    }

    /** When the core wants the next tick. */
    fun nextDeadline(): Long = core.nextDeadline()

    /** The local close of the session. */
    fun close(reason: Int): LinkResult = core.close(reason, clock.nowMs())

    /** Hands the next unit of the core to the sender, if the sender is idle and the transport is up. */
    fun pump() {
        if (busy) return
        if (!up) {
            drained = true
            return
        }
        val needed = core.wireUnitSize()
        if (buffer.size < needed) buffer = ByteArray(needed)
        val length = core.pollSend(buffer, clock.nowMs())
        if (length > 0 && outbox.trySend(Outgoing(epoch, buffer.copyOf(length))).isSuccess) busy = true
        drained = !busy
    }

    /** The transport took the unit. */
    fun sendDone() {
        busy = false
        drained = false
    }

    /**
     * The transport failed (Q60): an up session is lost at once, and nothing is sent until the next Up, which starts a
     * new one. A fault of a transport that is not up changes nothing.
     */
    fun fault() {
        if (up) down()
    }
}

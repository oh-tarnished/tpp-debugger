package dev.tpp.link.core.engine

import dev.tpp.link.core.AckStatus
import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.SessionLostCause
import dev.tpp.link.core.engine.channel.AppChannels
import dev.tpp.link.core.engine.security.HandshakeFacts
import dev.tpp.link.core.engine.security.NoHandshake
import dev.tpp.link.core.engine.security.SecureLink
import dev.tpp.link.core.packet.AckPacket
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.Packet

/** What the layers share: the settings, the session variables, the binding, the counters, the listener, the timers. */
internal class Services(
    val config: LinkConfig,
    val session: SessionData,
    val binding: Binding,
    val counters: Counters,
    val reporter: Reporter,
    val timers: Timers,
) {
    /** The protection of this link (spec 10); null for an off side, which has none of it. Set once by the engine. */
    var secure: SecureLink? = null
}

/**
 * The channel layer as the session layer sees it (spec 5 to 7 and 8.5): sequence numbers, slots, ACKs, messages and
 * calls, and channel 0 (SETUP, PING, CLOSE). The session layer hands it every valid DATA and ACK packet of an open
 * session, tells it when the session starts and ends, and asks it for the packets it has ready.
 *
 * The layer registers its own timers in [Services.timers] when it is built. It calls back through [SessionPort].
 * Time is the caller's: every method that can start a timer gets the time of the entry point. The application's
 * sends (publish, ping) are [app].
 */
internal interface ChannelLayer {
    /** What the PLAIN rule and the sealing of channel 0 ask about the handshake (spec 3.7); none without one. */
    val handshake: HandshakeFacts get() = NoHandshake

    /** The application's sends of this layer (publish, ping); a layer that is not written answers NOT_OPEN. */
    val app: AppChannels get() = NoApplication

    /** A valid DATA packet arrived in ESTABLISHED or OPEN, after the receive checks of spec 3.5 steps 1 to 6. */
    fun onData(
        packet: DataPacket,
        nowMs: Long,
    )

    /** A valid ACK packet arrived in ESTABLISHED or OPEN (spec 3.5 steps 1 to 6; next is spec 6.3). */
    fun onAck(
        packet: AckPacket,
        nowMs: Long,
    )

    /** The state just became ESTABLISHED (sizes frozen): queue the SETUP (spec 8.5). */
    fun established(nowMs: Long)

    /**
     * The session ended and the state has already changed (spec 8.7): fail what is in flight (completions, calls
     * UNAVAILABLE; a best-effort publish gets none), clear sequence numbers, slots, ACKs and call tables. The session
     * layer reports SESSION_LOST after this returns. Also called for a local close (then [queueClose] follows).
     */
    fun sessionEnded()

    /** The application closed the session: queue the CLOSE with [reason]; it is the next packet (spec 8.5). */
    fun queueClose(
        reason: Int,
        nowMs: Long,
    )

    /** Forgets a queued CLOSE that was not taken: the transport went down, or a new attempt started. */
    fun discardClose()

    /** Takes the queued CLOSE, if any (spec 5.5 item 1); returns it in any state. */
    fun takeClose(nowMs: Long): Packet?

    /** Takes the next ACK or DATA packet (spec 5.5 items 3 and 4), only asked in ESTABLISHED and OPEN. */
    fun takePacket(nowMs: Long): Packet?

    /** The largest packet size kept for a message that uses it (spec 4.2), 0 when no message does. */
    fun largestKeptPacketSize(): Int
}

/** What the channel layer calls on the session layer. */
internal interface SessionPort {
    /** My SETUP has final ACK OK and the peer's SETUP was processed: OPEN, with the agreed id count (spec 8.6). */
    fun open(agreedIds: Int)

    /** My SETUP was answered with [status] (UNSUPPORTED, MALFORMED, TOO_LARGE), or I answered the peer's so. */
    fun setupRefused(status: AckStatus)

    /** The session is lost for [cause] (RETRIES or CLOSE_RECEIVED; the others belong to the session layer). */
    fun lose(cause: SessionLostCause)
}

/** Builds the channel layer once the session layer exists. */
internal fun interface ChannelFactory {
    /** The channel layer for these [services] that calls back through [port]. */
    fun create(
        services: Services,
        port: SessionPort,
    ): ChannelLayer
}

/** The sends of a layer that is not written. */
internal object NoApplication : AppChannels

/** The channel layer until it is written: it drops what it gets and has nothing to send. */
internal class DroppingChannels : ChannelLayer {
    override fun onData(
        packet: DataPacket,
        nowMs: Long,
    ) = Unit

    override fun onAck(
        packet: AckPacket,
        nowMs: Long,
    ) = Unit

    override fun established(nowMs: Long) = Unit

    override fun sessionEnded() = Unit

    override fun queueClose(
        reason: Int,
        nowMs: Long,
    ) = Unit

    override fun discardClose() = Unit

    override fun takeClose(nowMs: Long): Packet? = null

    override fun takePacket(nowMs: Long): Packet? = null

    override fun largestKeptPacketSize(): Int = 0
}

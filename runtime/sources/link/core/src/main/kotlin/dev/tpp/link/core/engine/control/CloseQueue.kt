package dev.tpp.link.core.engine.control

import dev.tpp.link.core.engine.channel.ChannelSenders
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.Packet

/** The queued local CLOSE (spec 8.5): best effort on channel 0, the next packet returned in any state. */
internal class CloseQueue(
    private val senders: ChannelSenders,
) {
    private var packet: Packet? = null

    /** Queues the CLOSE with [reason] 0..255; it takes the next best-effort seq of channel 0. */
    fun queue(reason: Int) {
        packet = DataPacket(0, OP_CLOSE, false, senders.bestEffort[0].takeSeq(), null, byteArrayOf(reason.toByte()))
    }

    /** Takes the queued CLOSE, if any. */
    fun take(): Packet? = packet.also { packet = null }

    /** Forgets a CLOSE that was not taken. */
    fun discard() {
        packet = null
    }
}

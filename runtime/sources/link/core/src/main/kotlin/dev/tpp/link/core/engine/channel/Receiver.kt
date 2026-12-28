package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.engine.security.OP_SECURE
import dev.tpp.link.core.frame.DropReason
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.MessageKind

private const val OP_SETUP = 0
private const val OP_PING = 1
private const val OP_CLOSE = 2

/**
 * What the channel layer does with a DATA packet (spec 5.1, 5.4 step 1 and 2): an absent channel is answered
 * UNSUPPORTED without any state, a violation of the ACKREQ rules is dropped (PROTOCOL), everything else goes to the
 * receiver of its sequence space.
 */
internal class Receiver(
    private val env: ChannelEnv,
    private val out: AckOut,
    parts: ReceiveParts,
) {
    private val acknowledged = AckReceive(env, out, parts)
    private val bestEffort = BeReceive(env, out, parts)

    /** A valid DATA packet in ESTABLISHED or OPEN. */
    fun onData(
        packet: DataPacket,
        nowMs: Long,
    ) {
        when {
            packet.channel >= env.limits.channels -> absent(packet)
            violatesAckReq(packet) -> env.counters.drop(DropReason.PROTOCOL)
            packet.ackReq -> acknowledged.receive(packet, nowMs)
            else -> bestEffort.receive(packet, nowMs)
        }
    }

    /** A channel this side does not have: counted NO_CHANNEL only; an ACKREQ one is answered UNSUPPORTED (spec 5.1). */
    private fun absent(packet: DataPacket) {
        env.counters.drop(DropReason.NO_CHANNEL)
        if (packet.ackReq) out.markAbsent(packet.channel, packet.seq)
    }

    /** Spec 5.4 step 2: the ACKREQ rules of the kinds (first fragments only, Q29); no BE fragment on channel 0. */
    private fun violatesAckReq(packet: DataPacket): Boolean {
        val fragment = packet.fragment
        val first = fragment == null || fragment.offset == 0
        return if (packet.channel == 0) {
            (!packet.ackReq && fragment != null) || (first && controlViolation(packet))
        } else {
            first && !packet.ackReq && packet.kind in MessageKind.REQUEST..lastAckReqKind()
        }
    }

    /** The last kind that must have ACKREQ: RGRANT at a side that streams, else CANCEL (spec 5.4 step 2, 7.7). */
    private fun lastAckReqKind(): Int = if (env.streaming) MessageKind.RGRANT else MessageKind.CANCEL

    private fun controlViolation(packet: DataPacket): Boolean =
        when (packet.kind) {
            OP_SETUP, OP_PING -> !packet.ackReq
            OP_SECURE -> env.services.secure != null && !packet.ackReq
            OP_CLOSE -> packet.ackReq
            else -> false
        }
}

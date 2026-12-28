package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.frame.DropReason
import dev.tpp.link.core.packet.AckStatus

private const val MAX_SENDS = 9

/** What a sender does with the ACKs of its channel (spec 6.3, 14.2): the table of final and of progress ACKs. */
internal class AckAcks(
    private val env: ChannelEnv,
    private val sender: AckSender,
) {
    /** A final ACK with [status] (0..15) for [seq]: it completes the message, or starts the wait before a resend. */
    fun onFinal(
        seq: Int,
        status: Int,
        nowMs: Long,
    ) {
        val f = sender.flight
        when {
            f == null || f.seq != seq || f.phase == Phase.BUSY_WAIT || f.sentEnd < 0 -> { // Q32
                env.counters.drop(DropReason.UNSOLICITED_ACK)
            }

            status == AckStatus.BUSY && f.sends < MAX_SENDS && f.message.owner?.resendOnBusy(f.message) != false -> {
                sender.waitForResend(nowMs)
            }

            else -> {
                sender.finish(status)
            }
        }
    }

    /** A progress ACK for [seq] with [offset] payload bytes received in order. */
    fun onProgress(
        seq: Int,
        offset: Int,
        nowMs: Long,
    ) {
        val f = sender.flight
        val matches = f != null && f.seq == seq && f.phase != Phase.BUSY_WAIT && f.fragmented
        when {
            env.bothReliable() || f == null || !matches -> env.counters.drop(DropReason.UNSOLICITED_ACK)
            offset > f.sentEnd || offset >= f.message.payload.size -> env.counters.drop(DropReason.BAD_ACK)
            offset > f.ackedOffset -> advance(f, offset, nowMs)
            else -> Unit
        }
    }

    private fun advance(
        f: Flight,
        offset: Int,
        nowMs: Long,
    ) {
        f.ackedOffset = offset
        f.nextOffset = maxOf(f.nextOffset, offset)
        f.retries = 0
        f.timeout = env.timing.initial(env.bothReliable())
        f.outstanding.removeAll { it <= offset }
        f.repeating = f.repeating && f.nextOffset < f.sentEnd
        sender.rearm(nowMs)
    }
}

package dev.tpp.link.core.engine.call

import dev.tpp.link.core.engine.channel.OUTCOME_LOST
import dev.tpp.link.core.engine.channel.TxMessage
import dev.tpp.link.core.engine.channel.TxOwner
import dev.tpp.link.core.engine.channel.completionStatus
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.RequestHeader

/** What happens to a call when its REQUEST is taken, answered BUSY or has its final ACK (spec 7.4, 14.4). */
internal class RequestOwner(
    private val table: IssuedTable,
    private val ends: CallEnds,
    private val cancels: CancelQueue,
) : TxOwner {
    /** The deadline field is the time that is left when the first packet is taken, also after a BUSY resend. */
    override fun beforeFirstPacket(
        message: TxMessage,
        nowMs: Long,
    ) {
        val entry = table.byRequest(message)
        val header = message.header
        if (entry != null && header is RequestHeader) {
            val left = (entry.deadlineAt - nowMs).coerceIn(1L, MAX_DEADLINE_MS.toLong()).toInt()
            message.header = RequestHeader(header.id, header.callId, left)
        }
    }

    /** A REQUEST of a call that is cancelled or already replied is not sent again after BUSY (spec 14.4). */
    override fun resendOnBusy(message: TxMessage): Boolean = table.byRequest(message)?.state == CallState.ISSUED

    override fun finished(
        message: TxMessage,
        outcome: Int,
    ) {
        val entry = table.byRequest(message)
        if (entry != null && outcome != OUTCOME_LOST) {
            entry.request = null
            ended(entry, outcome)
        }
    }

    private fun ended(
        entry: IssuedEntry,
        outcome: Int,
    ) {
        val ok = outcome == AckStatus.OK
        when (entry.state) {
            CallState.ISSUED -> if (ok) toWaiting(entry) else ends.finish(entry, completionStatus(outcome))
            CallState.CANCELLING -> if (ok) cancels.enqueue(entry) else entry.free()
            CallState.REPLIED -> entry.free()
            else -> Unit
        }
    }

    private fun toWaiting(entry: IssuedEntry) {
        entry.state = CallState.WAITING
    }
}

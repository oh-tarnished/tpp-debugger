package dev.tpp.link.core.engine.call

import dev.tpp.link.core.LinkEventCode
import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.engine.channel.ChannelEnv
import dev.tpp.link.core.engine.channel.ChannelSenders
import dev.tpp.link.core.engine.channel.OUTCOME_LOST
import dev.tpp.link.core.engine.channel.TxMessage
import dev.tpp.link.core.engine.channel.TxOwner
import dev.tpp.link.core.engine.channel.completionStatus
import dev.tpp.link.core.engine.channel.isUntaken
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.GrantHeader
import dev.tpp.link.core.packet.MessageKind
import dev.tpp.link.core.packet.RitemHeader

/**
 * The streams of a served call (spec 7.7): the RITEMs of the reply stream that the callee sends, the GRANT it builds
 * for the request stream, and consume(). An RITEM or GRANT that ends with a final status other than OK is told to the
 * application as STREAM_FAILED, and the entry stays (spec 7.7); one of a call that is gone ends silently.
 */
internal class CalleeStreams(
    private val env: ChannelEnv,
    private val senders: ChannelSenders,
    private val table: ServedTable,
    private val checks: SendChecks,
) {
    private val owner =
        object : TxOwner {
            override fun beforeFirstPacket(
                message: TxMessage,
                nowMs: Long,
            ) {
                val header = message.header
                val entry = table.byOut(message)
                if (entry != null && header is GrantHeader) {
                    message.header = GrantHeader(header.callId, entry.stream.buildGrant(env.limits.streamWindow))
                }
            }

            override fun resendOnBusy(message: TxMessage): Boolean = table.byOut(message)?.state == ServedState.HANDLING

            override fun finished(
                message: TxMessage,
                outcome: Int,
            ) {
                val entry = table.byOut(message) ?: return
                entry.stream.out = null
                if (outcome != OUTCOME_LOST && outcome != AckStatus.OK) {
                    val status = completionStatus(outcome)
                    env.reporter.event(LinkEventCode.STREAM_FAILED, entry.callId, status.code)
                }
            }
        }

    /** An RITEM of the call [callId]; the results are those of spec 6.7 in its order. */
    fun ritem(
        callId: Int,
        payload: ByteArray,
    ): LinkResult {
        val entry = table.handling(callId)
        return if (entry == null) LinkResult.NOT_FOUND else checks.rejectStream(payload) ?: send(entry, payload)
    }

    /** consume(call, n) at the callee: the ITEMs of the request stream that the application has taken (spec 7.7). */
    fun consume(
        callId: Int,
        n: Int,
    ): LinkResult {
        val entry = table.handling(callId)
        return when {
            n <= 0 -> {
                LinkResult.INVALID_ARGUMENT
            }

            entry == null -> {
                LinkResult.NOT_FOUND
            }

            n > entry.stream.unconsumed -> {
                LinkResult.INVALID_ARGUMENT
            }

            else -> {
                if (entry.stream.consume(n, env.limits.streamWindow)) senders.offerPosition(entry.channel)
                LinkResult.OK
            }
        }
    }

    /** True when the GRANT of a call on [channel] waits for the position. */
    fun waiting(channel: Int): Boolean = table.inUse().any { it.pending && it.channel == channel }

    /** The GRANT of a call on [channel] that takes the position now, built from its entry, or null. */
    fun nextGrant(channel: Int): TxMessage? {
        val entry = table.inUse().firstOrNull { it.pending && it.channel == channel }
        entry?.stream?.grantWait = false
        return entry?.let {
            val message = TxMessage(it.channel, MessageKind.GRANT, true, GrantHeader(it.callId, 0), EMPTY, owner)
            message.needsSlot = false
            it.stream.out = message
            message
        }
    }

    /**
     * The call stops (CANCEL, deadline, REPLY accepted): the pending GRANT is forgotten and the RITEM or GRANT with no
     * packet taken, or waiting for a BUSY resend, is dropped (its seq is given back, spec 5.2). One in flight ends by
     * its final ACK, with no report and no resend, because the entry is gone.
     */
    fun stop(entry: ServedEntry) {
        val state = entry.stream
        state.grantWait = false
        val out = state.out ?: return
        val sender = senders.acknowledged[entry.channel]
        if (sender.isUntaken(out)) {
            state.out = null
            sender.dropUntaken(out)
        }
    }

    private fun send(
        entry: ServedEntry,
        payload: ByteArray,
    ): LinkResult =
        if (!entry.stream.hasCredit || senders.positionTaken(entry.channel) || !env.txSlots.hasFree) {
            env.canSend.blocked()
            LinkResult.WOULD_BLOCK
        } else {
            env.txSlots.take()
            entry.stream.countSent()
            val header = RitemHeader(entry.callId)
            val message = TxMessage(entry.channel, MessageKind.RITEM, true, header, payload.copyOf(), owner)
            entry.stream.out = message
            senders.submit(message)
            LinkResult.OK
        }

    private val ServedEntry.pending: Boolean get() = state == ServedState.HANDLING && stream.grantWait
}

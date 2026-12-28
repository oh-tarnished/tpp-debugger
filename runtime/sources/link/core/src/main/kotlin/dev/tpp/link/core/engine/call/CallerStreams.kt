package dev.tpp.link.core.engine.call

import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.LinkStatus
import dev.tpp.link.core.engine.channel.ChannelEnv
import dev.tpp.link.core.engine.channel.ChannelSenders
import dev.tpp.link.core.engine.channel.OUTCOME_LOST
import dev.tpp.link.core.engine.channel.TxMessage
import dev.tpp.link.core.engine.channel.TxOwner
import dev.tpp.link.core.engine.channel.completionStatus
import dev.tpp.link.core.engine.channel.isUntaken
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.EndHeader
import dev.tpp.link.core.packet.ItemHeader
import dev.tpp.link.core.packet.MessageHeader
import dev.tpp.link.core.packet.MessageKind
import dev.tpp.link.core.packet.RgrantHeader

/**
 * The streams of an issued call (spec 7.7): the ITEMs and the END of the request stream that the caller sends, the
 * RGRANT it builds for the reply stream, and consume(). The ITEM is an ordinary message in a transmit slot; the END and
 * the RGRANT are built from the call entry when they are taken and need no slot. [failed] is the caller's cancel with a
 * status: a stream message that ends with a final status other than OK fails the call (spec 7.7).
 */
internal class CallerStreams(
    private val env: ChannelEnv,
    private val senders: ChannelSenders,
    private val table: IssuedTable,
    private val checks: SendChecks,
    private val failed: (IssuedEntry, LinkStatus) -> Unit,
) {
    private val owner =
        object : TxOwner {
            override fun beforeFirstPacket(
                message: TxMessage,
                nowMs: Long,
            ) {
                val header = message.header
                val entry = table.byOut(message)
                if (entry != null && header is RgrantHeader) {
                    message.header = RgrantHeader(header.callId, entry.stream.buildGrant(env.limits.streamWindow))
                }
            }

            override fun resendOnBusy(message: TxMessage): Boolean = table.byOut(message)?.isOpen == true

            override fun finished(
                message: TxMessage,
                outcome: Int,
            ) {
                val entry = table.byOut(message) ?: return
                entry.stream.out = null
                if (outcome == OUTCOME_LOST) return
                when {
                    entry.state == CallState.REPLIED -> entry.free()
                    entry.isOpen && outcome != AckStatus.OK -> failed(entry, completionStatus(outcome))
                }
            }
        }

    /** An ITEM of the call [callId]; the results are those of spec 6.7 in its order. */
    fun item(
        callId: Int,
        payload: ByteArray,
    ): LinkResult {
        val entry = table.openCall(callId)
        return when {
            entry == null -> LinkResult.NOT_FOUND
            entry.stream.ended -> LinkResult.INVALID_ARGUMENT
            else -> checks.rejectStream(payload) ?: send(entry, payload)
        }
    }

    /** The END of the call [callId]: accepted at once, it takes the position when that is free (spec 7.7). */
    fun end(callId: Int): LinkResult {
        val entry = table.openCall(callId)
        return when {
            entry == null -> LinkResult.NOT_FOUND
            entry.stream.ended -> LinkResult.INVALID_ARGUMENT
            else -> checks.rejectStream(EMPTY) ?: queueEnd(entry)
        }
    }

    /** consume(call, n) at the caller: the RITEMs of the reply stream that the application has taken (spec 7.7). */
    fun consume(
        callId: Int,
        n: Int,
    ): LinkResult {
        val entry = table.openCall(callId)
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

    /** True when a grant or an END of a call on [channel] waits for the position. */
    fun waiting(channel: Int): Boolean = table.inUse().any { it.isOpen && it.channel == channel && it.pending }

    /** The RGRANT of a call on [channel] that takes the position now, built from its entry, or null. */
    fun nextGrant(channel: Int): TxMessage? {
        val entry = table.inUse().firstOrNull { it.isOpen && it.channel == channel && it.stream.grantWait }
        entry?.stream?.grantWait = false
        return entry?.let { built(it, MessageKind.RGRANT, RgrantHeader(it.callId, 0)) }
    }

    /** The END of a call on [channel] that takes the position now, or null. */
    fun nextEnd(channel: Int): TxMessage? {
        val entry = table.inUse().firstOrNull { it.isOpen && it.channel == channel && it.stream.endWait }
        entry?.stream?.endWait = false
        return entry?.let { built(it, MessageKind.END, EndHeader(it.callId)) }
    }

    /**
     * The call stops (cancel, deadline, REPLY; spec 7.7): the END and the grant that wait are forgotten, and the ITEM,
     * END or RGRANT with no packet taken, or waiting for a BUSY resend, is dropped (its seq is given back, spec 5.2).
     * True when a message of the call is still in flight.
     */
    fun stop(entry: IssuedEntry): Boolean {
        val state = entry.stream
        state.endWait = false
        state.grantWait = false
        val out = state.out ?: return false
        val sender = senders.acknowledged[entry.channel]
        val untaken = sender.isUntaken(out)
        if (untaken) {
            state.out = null
            sender.dropUntaken(out)
        }
        return !untaken
    }

    private fun send(
        entry: IssuedEntry,
        payload: ByteArray,
    ): LinkResult =
        if (!entry.stream.hasCredit || senders.positionTaken(entry.channel) || !env.txSlots.hasFree) {
            env.canSend.blocked()
            LinkResult.WOULD_BLOCK
        } else {
            env.txSlots.take()
            entry.stream.countSent()
            val header = ItemHeader(entry.callId)
            val message = TxMessage(entry.channel, MessageKind.ITEM, true, header, payload.copyOf(), owner)
            entry.stream.out = message
            senders.submit(message)
            LinkResult.OK
        }

    private fun queueEnd(entry: IssuedEntry): LinkResult =
        if (entry.state == CallState.ISSUED) {
            env.canSend.blocked() // the REQUEST holds the position (spec 14.4)
            LinkResult.WOULD_BLOCK
        } else {
            entry.stream.ended = true
            entry.stream.endWait = true
            senders.offerPosition(entry.channel)
            LinkResult.OK
        }

    private fun built(
        entry: IssuedEntry,
        kind: Int,
        header: MessageHeader,
    ): TxMessage {
        val message = TxMessage(entry.channel, kind, true, header, EMPTY, owner)
        message.needsSlot = false
        entry.stream.out = message
        return message
    }

    private val IssuedEntry.pending: Boolean get() = stream.endWait || stream.grantWait
}

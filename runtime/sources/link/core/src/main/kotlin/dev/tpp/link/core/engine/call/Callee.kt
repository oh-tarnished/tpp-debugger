package dev.tpp.link.core.engine.call

import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.LinkEventCode
import dev.tpp.link.core.LinkRequest
import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.engine.channel.ChannelEnv
import dev.tpp.link.core.engine.channel.ChannelSenders
import dev.tpp.link.core.engine.channel.OUTCOME_LOST
import dev.tpp.link.core.engine.channel.TxMessage
import dev.tpp.link.core.engine.channel.TxOwner
import dev.tpp.link.core.engine.channel.handlerStatus
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.MessageKind
import dev.tpp.link.core.packet.ReplyHeader
import dev.tpp.link.core.packet.RequestHeader

/**
 * The serving side (spec 7.3, 7.4, 14.5): the table of calls being served, the handler's result, reply() now or
 * later, the callee deadline and CANCEL. The REPLY is an ordinary acknowledged message of the channel layer.
 */
internal class Callee(
    private val env: ChannelEnv,
    private val senders: ChannelSenders,
) {
    /** True when a GRANT of a call on [channel] waits for the position. */
    fun waiting(channel: Int): Boolean = streams.waiting(channel)

    /** The table of served calls (spec 7.4). */
    val table = ServedTable(callTableSize(env.services.config.maxCalls), env.services.timers) { expired(it) }
    private val checks = SendChecks(env)

    /** The streams of the served calls: RITEMs, GRANTs and consume (spec 7.7). */
    val streams = CalleeStreams(env, senders, table, checks)

    private val owner =
        object : TxOwner {
            override fun finished(
                message: TxMessage,
                outcome: Int,
            ) {
                if (outcome != OUTCOME_LOST) table.byReply(message)?.free()
            }
        }

    /** Step 8 of spec 5.4: a call_id that is open is MALFORMED, a full table is BUSY, else the entry is reserved. */
    fun admit(header: RequestHeader): Int? {
        val entry = table.free()
        return when {
            table.find(header.callId) != null -> {
                AckStatus.MALFORMED
            }

            entry == null -> {
                AckStatus.BUSY
            }

            else -> {
                entry.state = ServedState.RESERVED
                entry.callId = header.callId
                entry.stream.start(env.session.peer.streamWindow, env.limits.streamWindow)
                null
            }
        }
    }

    /** A REQUEST that was admitted and answered with anything but OK, or never completed, frees its entry. */
    fun abandoned(header: RequestHeader) {
        val entry = table.find(header.callId)
        if (entry != null && entry.state != ServedState.REPLYING) entry.free()
    }

    /** The REQUEST is complete (spec 7.3): the entry is HANDLING, its deadline starts, the handler runs. */
    fun deliver(
        channel: Int,
        header: RequestHeader,
        payload: ByteArray,
        nowMs: Long,
    ): Int {
        val entry = table.find(header.callId)
        return if (entry == null || entry.state != ServedState.RESERVED) {
            AckStatus.BUSY
        } else {
            entry.state = ServedState.HANDLING
            entry.channel = channel
            entry.timer.start(nowMs, header.deadlineMs.toLong())
            val request = LinkRequest(channel, header.id, header.callId, header.deadlineMs, payload)
            val result = env.reporter.handler { it.onRequest(request) }
            answer(entry, result)
        }
    }

    /** A CANCEL arrived: a call being handled is freed and the handler is told; it is answered OK in any case. */
    fun cancelled(callId: Int): Int {
        val entry = table.find(callId)
        if (entry != null && entry.state == ServedState.HANDLING) {
            streams.stop(entry)
            entry.free()
            env.reporter.event(LinkEventCode.CALL_CANCELLED, callId)
        }
        return AckStatus.OK
    }

    /**
     * Answers a served call (spec 6.7, 14.5); NOT_FOUND for a call that is not being handled. Q34: the order is
     * INVALID_ARGUMENT, NOT_FOUND, NOT_OPEN, TOO_LARGE, NO_CODEC, WOULD_BLOCK.
     */
    fun reply(
        callId: Int,
        status: Int,
        payload: ByteArray,
    ): LinkResult {
        val entry = table.find(callId)
        return when {
            status !in 0..MAX_REPLY_STATUS -> { // Q34
                LinkResult.INVALID_ARGUMENT
            }

            entry == null || entry.state != ServedState.HANDLING -> {
                LinkResult.NOT_FOUND
            }

            else -> {
                checks.reject(null, payload) ?: send(entry, status, payload) // Q37: NOT_OPEN before OPEN
            }
        }
    }

    /** The session ended: every entry is freed, without an event (spec 8.7). */
    fun sessionEnded() = table.reset()

    private fun answer(
        entry: ServedEntry,
        result: LinkResult,
    ): Int =
        if (entry.state == ServedState.REPLYING) {
            if (result != LinkResult.OK) env.counters.add(LinkCounter.HANDLER_BAD_RESULT)
            AckStatus.OK
        } else {
            handlerStatus(result, env.counters)
        }

    private fun send(
        entry: ServedEntry,
        status: Int,
        payload: ByteArray,
    ): LinkResult =
        if (senders.positionTaken(entry.channel) || !env.txSlots.hasFree) {
            env.canSend.blocked()
            LinkResult.WOULD_BLOCK
        } else {
            env.txSlots.take()
            val header = ReplyHeader(entry.callId, status)
            val message = TxMessage(entry.channel, MessageKind.REPLY, true, header, payload.copyOf(), owner)
            entry.reply = message
            entry.state = ServedState.REPLYING
            entry.stream.grantWait = false // spec 14.5: the request stream is over for the entry
            entry.timer.stop()
            senders.submit(message)
            LinkResult.OK
        }

    /** The callee deadline passed while the call was being handled: freed, the handler is told (spec 7.4). */
    private fun expired(entry: ServedEntry) {
        val callId = entry.callId
        env.counters.add(LinkCounter.CALLS_EXPIRED)
        streams.stop(entry)
        entry.free()
        env.reporter.event(LinkEventCode.CALL_EXPIRED, callId)
    }
}

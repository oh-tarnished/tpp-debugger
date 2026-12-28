package dev.tpp.link.core.engine.call

import dev.tpp.link.core.CallStart
import dev.tpp.link.core.LinkCompletion
import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.LinkStatus
import dev.tpp.link.core.engine.Times
import dev.tpp.link.core.engine.channel.ChannelEnv
import dev.tpp.link.core.engine.channel.ChannelSenders
import dev.tpp.link.core.engine.channel.TxMessage
import dev.tpp.link.core.engine.channel.isUntaken
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.MessageKind
import dev.tpp.link.core.packet.ReplyHeader
import dev.tpp.link.core.packet.RequestHeader

/**
 * The calling side (spec 7.4, 14.4): call, cancel, the deadline timer, the REPLY. The REQUEST and the CANCEL are
 * ordinary acknowledged messages of the channel layer ([RequestOwner], [CancelQueue]).
 */
internal class Caller(
    private val env: ChannelEnv,
    private val senders: ChannelSenders,
) {
    /** The table of issued calls (spec 7.4). */
    val table = IssuedTable(callTableSize(env.services.config.maxCalls), env.services.timers) { expired(it) }
    private val ends = CallEnds(env)
    private val cancels = CancelQueue(senders, table)
    private val requests = RequestOwner(table, ends, cancels)
    private val checks = SendChecks(env)

    /** The streams of the issued calls: items, END, grants and consume (spec 7.7). */
    val streams = CallerStreams(env, senders, table, checks) { entry, status -> terminate(entry, status) }

    /** Starts a call (spec 6.7: the local rejections in their order, then WOULD_BLOCK, then the REQUEST is queued). */
    fun call(
        channel: Int,
        id: Int,
        deadlineMs: Int,
        payload: ByteArray,
        nowMs: Long,
    ): CallStart {
        val invalid = channel !in 1 until env.limits.channels || deadlineMs !in 1..MAX_DEADLINE_MS
        val rejected = if (invalid) LinkResult.INVALID_ARGUMENT else checks.reject(id, payload)
        val entry = table.free()
        return when {
            rejected != null -> {
                CallStart(rejected, 0)
            }

            entry == null || senders.positionTaken(channel) || !env.txSlots.hasFree -> {
                env.canSend.blocked()
                CallStart(LinkResult.WOULD_BLOCK, 0)
            }

            else -> {
                val callId = table.nextId()
                val header = RequestHeader(id, callId, deadlineMs)
                val message = TxMessage(channel, MessageKind.REQUEST, true, header, payload.copyOf(), requests)
                issue(entry, message, deadlineMs, nowMs)
                CallStart(LinkResult.OK, callId)
            }
        }
    }

    /** Completes the call with CANCELLED at once and sends a CANCEL when it is needed (spec 7.4). */
    fun cancel(callId: Int): LinkResult {
        val entry = table.find(callId)
        return when {
            entry == null || entry.state == CallState.REPLIED -> {
                LinkResult.NOT_FOUND
            }

            entry.state == CallState.CANCELLING -> {
                LinkResult.OK
            }

            else -> {
                terminate(entry, LinkStatus.CANCELLED)
                LinkResult.OK
            }
        }
    }

    /** A REPLY (spec 7.3) completes a call that is open and not cancelled; else it is dropped and answered OK. */
    fun onReply(
        header: ReplyHeader,
        payload: ByteArray,
    ): Int {
        val entry = table.openCall(header.callId)
        val status = checkNotNull(LinkStatus.fromCode(header.reportedStatus))
        if (entry != null) {
            env.canSend.deferring {
                val inFlight = streams.stop(entry) // spec 7.7: the messages with no packet taken are dropped
                if (entry.state == CallState.ISSUED || inFlight) {
                    entry.state = CallState.REPLIED
                    entry.timer.stop()
                    ends.complete(entry, status, payload)
                } else {
                    ends.finish(entry, status, payload)
                }
            }
        }
        return AckStatus.OK
    }

    /** True when a CANCEL, a grant or an END waits for the in-flight position of [channel]. */
    fun waitingForPosition(channel: Int): Boolean = cancels.isWaiting(channel) || streams.waiting(channel)

    /** The waiting CANCEL that takes the freed position of [channel], or null. */
    fun nextCancel(channel: Int): TxMessage? = cancels.next(channel)

    /** The session ended: every open call fails with UNAVAILABLE, the tables are cleared (spec 8.7). */
    fun sessionEnded() {
        val failed =
            table
                .inUse()
                .filter { it.state == CallState.ISSUED || it.state == CallState.WAITING }
                .map { LinkCompletion(it.callId, it.channel, LinkStatus.UNAVAILABLE, EMPTY) }
        table.reset()
        cancels.clear()
        failed.forEach { ends.report(it) }
    }

    /** The REQUEST takes a transmit slot and a call entry; the deadline counts from now (spec 7.4). */
    private fun issue(
        entry: IssuedEntry,
        message: TxMessage,
        deadlineMs: Int,
        nowMs: Long,
    ) {
        env.txSlots.take()
        entry.stream.start(env.session.peer.streamWindow, env.limits.streamWindow)
        entry.state = CallState.ISSUED
        entry.callId = checkNotNull(message.header as? RequestHeader).callId
        entry.channel = message.channel
        entry.request = message
        entry.deadlineAt = Times.plus(nowMs, deadlineMs.toLong())
        entry.timer.start(nowMs, deadlineMs.toLong())
        senders.submit(message)
    }

    /** The deadline passed: DEADLINE_EXCEEDED, then the cancel of spec 7.4. Replied and Cancelling have no timer. */
    private fun expired(entry: IssuedEntry) {
        env.counters.add(LinkCounter.CALLS_EXPIRED)
        terminate(entry, LinkStatus.DEADLINE_EXCEEDED)
    }

    /**
     * A cancel() or a deadline: the call completes with [status] at once and becomes Cancelling. A REQUEST that no
     * packet of was taken is dropped with its entry (no CANCEL); an acknowledged REQUEST gets its CANCEL now; a
     * REQUEST in flight gets it when its final ACK is OK ([RequestOwner]). A CANCEL that is made now is queued before
     * the completion is reported (spec 7.4), so a send on the channel from the completion is WOULD_BLOCK.
     */
    private fun terminate(
        entry: IssuedEntry,
        status: LinkStatus,
    ) {
        val wasWaiting = entry.state == CallState.WAITING
        val request = entry.request
        entry.state = CallState.CANCELLING
        entry.timer.stop()
        val sender = senders.acknowledged[entry.channel]
        env.canSend.deferring {
            if (wasWaiting) {
                cancels.enqueue(entry) // spec 7.4: the CANCEL takes or reserves the position before the completion
                streams.stop(entry)
                ends.complete(entry, status)
            } else {
                streams.stop(entry)
                ends.complete(entry, status)
                if (request != null && sender.isUntaken(request)) {
                    entry.free()
                    sender.dropUntaken(request)
                }
            }
        }
    }
}

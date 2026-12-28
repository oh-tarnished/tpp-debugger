package dev.tpp.link

import dev.tpp.link.core.LinkCompletion
import dev.tpp.link.core.LinkItem
import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.LinkStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * What one call keeps for its streams: the items that the core delivered and the application has not taken. The core
 * never delivers more than its stream window, so the queue is bounded by credit and needs no limit of its own. For a
 * call of this link, [accepted] gets the call id when the core took the REQUEST; for a call that is served here,
 * [failure] gets the status when the core reports STREAM_FAILED (spec 7.7).
 */
internal class Inbox {
    val queue: Channel<ByteArray> = Channel(Channel.UNLIMITED)
    val accepted: CompletableDeferred<Int> = CompletableDeferred()
    val failure: CompletableDeferred<CallFailed> = CompletableDeferred()
}

/** The context element of the coroutine of a served streaming call: its [inbox] and the way to send and consume. */
internal class ServedCall(
    val callId: Int,
    val channel: Int,
    val inbox: Inbox,
    val submitter: Submitter,
) : AbstractCoroutineContextElement(Key) {
    /** The key of [ServedCall] in a coroutine context. */
    companion object Key : CoroutineContext.Key<ServedCall>
}

/**
 * The inboxes of the streaming calls: the RITEMs of the calls that this link made (by call id) and the ITEMs of the
 * calls that it serves. Owner only: the listener of the core and the sends read and write it.
 */
internal class Streams {
    private val callers = HashMap<Int, Inbox>()
    private val callees = HashMap<Int, Inbox>()

    /** The core took the REQUEST of a streamed call [op]: its RITEMs go to its inbox from now on. */
    fun accepted(op: Operation) {
        val inbox = op.stream ?: return
        callers[op.callId] = inbox
        inbox.accepted.complete(op.callId)
    }

    /** A call is served here whose handler takes items: its ITEMs go to the returned inbox. */
    fun openCallee(callId: Int): Inbox = Inbox().also { callees[callId] = it }

    /** An item of the core: queued for the collector of its call, or refused NO_HANDLER when nobody takes it. */
    fun deliver(item: LinkItem): LinkResult {
        val inbox = (if (item.reply) callers else callees)[item.callId] ?: return LinkResult.NO_HANDLER
        return if (inbox.queue.trySend(item.payload).isSuccess) LinkResult.OK else LinkResult.NO_HANDLER
    }

    /** The call [completion] ended: its collector gets what is queued, then the end, or [CallFailed] for a status. */
    fun completed(completion: LinkCompletion) {
        if (completion.callId == 0) return
        val failed = completion.status != LinkStatus.OK
        endCaller(completion.callId, if (failed) CallFailed(completion.status, completion.payload) else null)
    }

    /** A call of this link ends for its inbox, with [cause] when it failed. */
    fun endCaller(
        callId: Int,
        cause: CallFailed?,
    ) {
        callers.remove(callId)?.queue?.close(cause)
    }

    /** The request stream of a served call ended (END, spec 7.7), or the call ended: its collector ends. */
    fun endCallee(callId: Int) {
        callees.remove(callId)?.queue?.close()
    }

    /** The core reports STREAM_FAILED for a served call: its handler fails with [status] (spec 7.7). */
    fun streamFailed(
        callId: Int,
        status: Int,
    ) {
        // OK is no failure: CallFailed refuses it
        val known = LinkStatus.fromCode(status)?.takeIf { it != LinkStatus.OK } ?: LinkStatus.INTERNAL
        callees[callId]?.failure?.complete(CallFailed(known))
    }

    /** The session ended: no served call goes on. */
    fun endCallees() {
        callees.values.forEach { it.queue.close() }
        callees.clear()
    }

    /** The link is closed: every collector ends with [cause]. */
    fun closeAll(cause: LinkException) {
        (callers.values + callees.values).forEach { it.queue.close(cause) }
        callers.clear()
        callees.clear()
    }
}

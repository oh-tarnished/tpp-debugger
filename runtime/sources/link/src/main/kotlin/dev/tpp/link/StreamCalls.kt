package dev.tpp.link

import dev.tpp.link.core.CallSide
import dev.tpp.link.core.LinkRequest
import dev.tpp.link.core.LinkStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration

internal val NO_BYTES = ByteArray(0)

/** A call of a streaming method that the core accepted: its operation (the end of the call) and its call id. */
internal class StreamedCall(
    val op: Operation,
    val callId: Int,
    val inbox: Inbox,
)

/** Sends the REQUEST of a streamed call and waits until the core has accepted it (the call id is then known). */
internal suspend fun Submitter.open(
    channel: Int,
    id: Int,
    payload: ByteArray,
    timeout: Duration,
): StreamedCall {
    val inbox = Inbox()
    val op = Operation(OpKind.CALL, channel, id, timeout.wholeMillisecondsUp(), payload)
    op.stream = inbox
    op.result.invokeOnCompletion { cause -> if (cause != null) inbox.accepted.completeExceptionally(cause) }
    submit(op)
    try {
        return StreamedCall(op, inbox.accepted.await(), inbox)
    } catch (cancelled: CancellationException) {
        abandon(op)
        throw cancelled
    }
}

/** Ends the call of [call] when its collector or caller leaves before the end: the core cancels it (spec 7.4). */
internal fun Submitter.leave(call: StreamedCall) {
    if (!call.op.result.isCompleted) abandon(call.op)
}

/**
 * Sends every element of [requests] as an ITEM of [call], then END. A send that fails because the call ended
 * meanwhile is no failure of its own: the outcome of the call is what the caller reports.
 */
internal suspend fun <Q : Any> Submitter.sendRequests(
    call: StreamedCall,
    channel: Int,
    codec: Codec<Q>,
    requests: Flow<Q>,
) {
    try {
        requests.collect { execute(Operation(OpKind.ITEM, channel, call.callId, 0, codec.encode(it))) }
        execute(Operation(OpKind.END, channel, call.callId, 0, NO_BYTES))
    } catch (failure: LinkException) {
        if (!call.op.result.isCompleted) throw failure
    }
}

/**
 * The reply items of [call] as a flow: collecting an item is what consumes it, so a collector that is slow holds the
 * sender back (spec 7.7 rule 2). The flow ends with the call, and throws [CallFailed] when its status is not OK.
 */
internal fun <R : Any> Submitter.replyItems(
    call: StreamedCall,
    codec: Codec<R>,
): Flow<R> =
    flow {
        for (payload in call.inbox.queue) {
            emit(codec.decodeOrFail(payload))
            consume(CallSide.CALLER, call.callId, 1)
        }
        call.op.result.await()
    }

/** The ITEMs of a served call as a flow: collecting one consumes it; a payload that is not valid fails the call. */
internal fun <Q : Any> ServedCall.requests(codec: Codec<Q>): Flow<Q> =
    flow {
        for (payload in inbox.queue) {
            val value =
                runCatching { codec.decodeOrFail(payload) }
                    .getOrElse { throw if (it is DecodeFailed) CallFailed(LinkStatus.INVALID_ARGUMENT) else it }
            emit(value)
            submitter.consume(CallSide.CALLEE, callId, 1)
        }
    }

/** Sends every element of [replies] as an RITEM; a send waits while the credit of the caller is used up. */
internal suspend fun <R : Any> ServedCall.sendReplies(
    codec: Codec<R>,
    replies: Flow<R>,
) {
    replies.collect { submitter.execute(Operation(OpKind.RITEM, channel, callId, 0, codec.encode(it))) }
}

/**
 * Serves a streaming method: [body] runs in the coroutine of the call, which has its inbox. STREAM_FAILED (spec 7.7)
 * ends the handler with the status that the core reports, which becomes the status of the REPLY.
 */
internal fun Link.serveStream(
    channel: Int,
    id: Int,
    body: suspend (ServedCall, LinkRequest) -> ByteArray,
) = serveCalls(channel, id, true) { request ->
    val call = checkNotNull(coroutineContext[ServedCall]) { "a streaming call has its inbox" }
    coroutineScope {
        val watcher = launch { throw call.inbox.failure.await() }
        body(call, request).also { watcher.cancel() }
    }
}

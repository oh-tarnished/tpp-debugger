package dev.tpp.link

import dev.tpp.link.core.LinkStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlin.time.Duration

/*
 * The typed layer of the streaming calls (spec 7.7, api.md 1.3): the three shapes of the convention table, on Flow. The
 * caller's flows are cold: nothing is sent before they are collected. Backpressure comes from the credit of the
 * protocol: a send suspends while the peer has no room, nothing is dropped, and an item counts as consumed when its
 * collector has taken it. Cancelling the collector or the calling coroutine cancels the call; a final status other than
 * OK reaches the caller as [CallFailed]. [timeout] is the deadline of the whole call, the streams included.
 */

/**
 * Calls [method]: every element of [requests] is sent as an item, then the end of the request stream, and the reply of
 * the callee is returned, decoded. The REQUEST has no payload. Items wait while the callee has no room, so a slow
 * callee slows [requests] down. Failures: [StreamingUnsupported] when either side has no stream window (nothing is
 * sent); [CallFailed] for a status of the callee, the deadline or a lost session (the call is cancelled and [requests]
 * stops); an exception of [requests] or of the codec ends the call with that exception and cancels it.
 */
public suspend fun <Q : Any, R : Any> Link.callStream(
    method: ClientStreamMethod<Q, R>,
    requests: Flow<Q>,
    timeout: Duration,
): R {
    val call = submitter.open(method.channel, method.id, NO_BYTES, timeout)
    try {
        return coroutineScope {
            val sender = launch { submitter.sendRequests(call, method.channel, method.request, requests) }
            val reply = call.op.result.await()
            sender.cancel()
            method.reply.decodeOrFail(reply)
        }
    } finally {
        submitter.leave(call)
    }
}

/**
 * Calls [method] with [request] and returns the reply items as a cold flow: the call starts when the flow is collected
 * and ends with it. The flow completes when the callee replied with status 0, and throws [CallFailed] for another
 * status, the deadline or a lost session. A collector that is slow holds the callee back; a collector that stops (or is
 * cancelled) cancels the call. A reply item that cannot be decoded throws [DecodeFailed] and cancels the call.
 */
public fun <Q : Any, R : Any> Link.callStream(
    method: ServerStreamMethod<Q, R>,
    request: Q,
    timeout: Duration,
): Flow<R> =
    flow {
        val call = submitter.open(method.channel, method.id, method.request.encode(request), timeout)
        try {
            submitter.replyItems(call, method.reply).collect { emit(it) }
        } finally {
            submitter.leave(call)
        }
    }

/**
 * Calls [method]: the elements of [requests] are sent as items, then the end, while the reply items are returned as a
 * cold flow, each decoded and consumed when its collector has taken it. The rules of the two functions above apply.
 * [requests] runs in a coroutine of the collector; the first failure of [requests] or of the call ends the flow.
 */
public fun <Q : Any, R : Any> Link.callStream(
    method: BidiStreamMethod<Q, R>,
    requests: Flow<Q>,
    timeout: Duration,
): Flow<R> =
    flow {
        val call = submitter.open(method.channel, method.id, NO_BYTES, timeout)
        try {
            coroutineScope {
                launch { submitter.sendRequests(call, method.channel, method.request, requests) }
                submitter.replyItems(call, method.reply).collect { emit(it) }
            }
        } finally {
            submitter.leave(call)
        }
    }

/**
 * Serves [method]: [handler] gets the items of the request as a flow that it collects once, and returns the response.
 * Collecting an item consumes it, so a handler that is slow holds the caller back. The rules of [Link.serve] apply
 * (own coroutine, [CallFailed] gives its status, another exception INTERNAL, cancelled by CANCEL, deadline or the loss
 * of the session). An item that cannot be decoded ends the call with INVALID_ARGUMENT. When the core reports that an
 * item of the call failed for the peer (STREAM_FAILED), the handler is cancelled and the REPLY carries that status.
 *
 * What the handler sees when its call ends before it returns: when the caller cancels, or the deadline of the call
 * passes here, its coroutine is cancelled with a [CancellationException] whose message is "call N ended" (the core
 * reports CALL_CANCELLED or CALL_EXPIRED); when the session is lost, with the message "the session ended". The
 * cancellation arrives where the handler suspends (a collect of the request flow, any other suspension), `finally`
 * blocks run, nothing is replied (a result returned after the end is dropped), no coroutine of the call is left, and
 * the next call of the method is served by [handler] in a new coroutine.
 */
public fun <Q : Any, R : Any> Link.serve(
    method: ClientStreamMethod<Q, R>,
    handler: suspend (Flow<Q>) -> R,
): Job =
    serveStream(method.channel, method.id) { call, _ ->
        method.reply.encode(handler(call.requests(method.request)))
    }

/**
 * Serves [method]: [handler] gets the decoded request and returns the reply items as a flow, which is collected here;
 * each element is sent as an item and waits while the caller has no room. When the flow completes the REPLY has
 * status 0 and no payload; a [CallFailed] from [handler] or from the flow is the status of the REPLY. The other
 * rules are those of [serve] for a [ClientStreamMethod].
 *
 * What the handler sees when its call ends before the flow completes: the coroutine that collects the flow is
 * cancelled with a [CancellationException] ("call N ended" when the caller cancels or the deadline passes here, "the
 * session ended" when the session is lost), so the flow throws it where it suspends, stops being collected (no more
 * items are sent) and its `finally` blocks run. No REPLY is sent, no coroutine of the call is left, and the next call
 * of the method is served normally.
 */
public fun <Q : Any, R : Any> Link.serve(
    method: ServerStreamMethod<Q, R>,
    handler: suspend (Q) -> Flow<R>,
): Job =
    serveStream(method.channel, method.id) { call, request ->
        val value =
            runCatching { method.request.decodeOrFail(request.payload) }
                .getOrElse { throw if (it is DecodeFailed) CallFailed(LinkStatus.INVALID_ARGUMENT) else it }
        call.sendReplies(method.reply, handler(value))
        NO_BYTES
    }

/**
 * Serves [method]: [handler] gets the request items as a flow and returns the reply items as a flow; both are used from
 * the coroutine of the call, so a handler that maps one to the other works in lock step with its peer. The rules of the
 * other two [serve] functions apply.
 *
 * What the handler sees when its call ends before the reply flow completes: the coroutine that collects the reply flow
 * (and so also the request flow, when the reply flow collects it) is cancelled with a [CancellationException] ("call N
 * ended" when the caller cancels or the deadline passes here, "the session ended" when the session is lost). Both flows
 * stop where they suspend and their `finally` blocks run; no REPLY is sent, no coroutine of the call is left, and the
 * next call of the method is served normally.
 */
public fun <Q : Any, R : Any> Link.serve(
    method: BidiStreamMethod<Q, R>,
    handler: suspend (Flow<Q>) -> Flow<R>,
): Job =
    serveStream(method.channel, method.id) { call, _ ->
        call.sendReplies(method.reply, handler(call.requests(method.request)))
        NO_BYTES
    }

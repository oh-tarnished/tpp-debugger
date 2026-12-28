package dev.tpp.link

import dev.tpp.link.core.LinkRequest
import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.LinkStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/** A call being served: its id and the coroutine of the handler. */
internal class ServeToken(
    val callId: Int,
    var job: Job? = null,
)

/**
 * The calls being served. A handler runs in its own coroutine, a child of the job returned by [Link.serve], never in
 * the owner; its answer comes back as a reply operation. The coroutine is cancelled when the core reports
 * CALL_CANCELLED or CALL_EXPIRED, or when the session ends. Owner only, except the coroutines themselves.
 */
internal class Served(
    private val scope: CoroutineScope,
    private val registry: Registry,
    private val commands: SendChannel<Command>,
    private val streams: Streams,
    private val submitter: Submitter,
) {
    private val running = HashMap<Int, ServeToken>()

    /** Starts the handler of [request]; the handler result of the core: OK, or NO_HANDLER when nobody serves it. */
    fun start(request: LinkRequest): LinkResult {
        val handler = registry.handlerFor(request.channel, request.id) ?: return LinkResult.NO_HANDLER
        val token = ServeToken(request.callId)
        running[request.callId]?.job?.cancel()
        running[request.callId] = token
        val context = if (handler.streaming) streamContext(request) else EmptyCoroutineContext
        token.job = handler.scope.launch(context) { answer(handler, request, token) }
        return LinkResult.OK
    }

    private fun streamContext(request: LinkRequest): CoroutineContext =
        ServedCall(request.callId, request.channel, streams.openCallee(request.callId), submitter)

    /** CALL_CANCELLED or CALL_EXPIRED: stops the handler, which sends no reply. */
    fun cancel(callId: Int) {
        streams.endCallee(callId)
        running.remove(callId)?.job?.cancel(CancellationException("call $callId ended"))
    }

    /** The session ended: every served call is freed by the core, so every handler stops. */
    fun cancelAll() {
        streams.endCallees()
        if (running.isEmpty()) return
        val tokens = running.values.toList()
        running.clear()
        tokens.forEach { it.job?.cancel(CancellationException("the session ended")) }
    }

    /**
     * A reply was refused as NOT_OPEN (Q120): the call is still being served, so a CANCEL, an expiry or the end of the
     * session can still end it before the event OPEN; [finish] then says no.
     */
    fun park(token: ServeToken) {
        running[token.callId] = token
    }

    /** True when [token] is still the live entry of its call (and then it is finished: the reply may be sent). */
    fun finish(token: ServeToken?): Boolean = token != null && claim(token)

    private fun claim(token: ServeToken): Boolean {
        val live = running.remove(token.callId, token)
        if (live) streams.endCallee(token.callId)
        return live
    }

    // Q64: a handler that throws CallFailed replies with its status, any other exception with INTERNAL.
    private suspend fun answer(
        handler: Handler,
        request: LinkRequest,
        token: ServeToken,
    ) {
        val outcome = runCatching { handler.run(request) }
        val failure = outcome.exceptionOrNull()
        if (failure is CancellationException) throw failure
        val reply =
            when (failure) {
                null -> replyTo(request, LinkStatus.OK, outcome.getOrThrow())
                is CallFailed -> replyTo(request, failure.status, failure.detail)
                else -> replyTo(request, LinkStatus.INTERNAL, ByteArray(0))
            }
        reply.token = token
        commands.trySend(Command.Submit(reply))
    }

    private fun replyTo(
        request: LinkRequest,
        status: LinkStatus,
        payload: ByteArray,
    ) = Operation(OpKind.REPLY, request.channel, request.callId, status.code, payload)
}

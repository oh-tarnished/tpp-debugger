package dev.tpp.link

import dev.tpp.link.core.LinkCompletion
import dev.tpp.link.core.LinkEvent
import dev.tpp.link.core.LinkEventCode
import dev.tpp.link.core.LinkItem
import dev.tpp.link.core.LinkListener
import dev.tpp.link.core.LinkMessage
import dev.tpp.link.core.LinkRequest
import dev.tpp.link.core.LinkResult

/**
 * The callbacks of the core. They run inside an entry point of the core, on the owner, and never call the core: a
 * message goes to the queues of its collectors (without suspending), a request starts a handler coroutine, a
 * completion resumes its caller, an event is recorded for the owner.
 */
internal class Listener(
    private val registry: Registry,
    private val served: Served,
    private val pending: Pending,
    private val reports: Reports,
    private val streams: Streams,
) : LinkListener {
    override fun onMessage(message: LinkMessage): LinkResult = registry.deliver(message)

    override fun onRequest(request: LinkRequest): LinkResult = served.start(request)

    override fun onItem(item: LinkItem): LinkResult = streams.deliver(item)

    override fun onResult(completion: LinkCompletion) {
        pending.complete(completion)
        streams.completed(completion)
    }

    override fun onEvent(event: LinkEvent) {
        reports.record(event)
        when (event.code) {
            LinkEventCode.CALL_CANCELLED, LinkEventCode.CALL_EXPIRED -> served.cancel(event.arg)
            LinkEventCode.SESSION_LOST -> served.cancelAll()
            LinkEventCode.REQUEST_END -> streams.endCallee(event.arg)
            LinkEventCode.STREAM_FAILED -> streams.streamFailed(event.arg, event.arg2)
            else -> Unit
        }
    }
}

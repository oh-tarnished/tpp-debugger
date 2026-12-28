package dev.tpp.link.ports

import dev.tpp.link.Link
import dev.tpp.link.ServerStreamMethod
import dev.tpp.link.callStream
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * The calling side of a call with one request and a stream of replies (generator.md 12.5): the member is the
 * operation itself, so that a call reads `service.method(...)`. Holds no state: it calls the typed function of the
 * link.
 *
 * @param Q the type of the request
 * @param R the type of each reply item
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 * @param deadline the default timeout of [invoke]: the deadline of the method in the table
 */
public class ServerStreamCaller<Q : Any, R : Any>(
    private val link: Link,
    private val method: ServerStreamMethod<Q, R>,
    private val deadline: Duration,
) {
    /**
     * Returns the reply items as a cold flow: the call starts when the flow is collected and ends with it; collecting
     * an item consumes it, so a slow collector holds the callee back, and a collector that stops cancels the call.
     * The failures are those of [callStream].
     *
     * @param request the request
     * @param timeout the deadline of the whole call, by default the deadline of the method in the table. For a stream
     *   it covers the whole stream (every request item, every reply item and the final reply), not one item.
     */
    public operator fun invoke(
        request: Q,
        timeout: Duration = deadline,
    ): Flow<R> = link.callStream(method, request, timeout)
}

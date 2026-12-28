package dev.tpp.link.ports

import dev.tpp.link.ClientStreamMethod
import dev.tpp.link.Link
import dev.tpp.link.callStream
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * The calling side of a call with a stream of requests and one reply (generator.md 12.5): the member is the operation
 * itself, so that a call reads `service.method(...)`. Holds no state: it calls the typed function of the link.
 *
 * @param Q the type of each request item
 * @param R the type of the reply
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 * @param deadline the default timeout of [invoke]: the deadline of the method in the table
 */
public class ClientStreamCaller<Q : Any, R : Any>(
    private val link: Link,
    private val method: ClientStreamMethod<Q, R>,
    private val deadline: Duration,
) {
    /**
     * Sends every element of [requests] as an item, then the end of the request stream, and returns the decoded
     * reply. The items wait while the callee has no room. The failures are those of [callStream].
     *
     * @param requests the request items
     * @param timeout the deadline of the whole call, by default the deadline of the method in the table. For a stream
     *   it covers the whole stream (every request item, every reply item and the final reply), not one item.
     */
    public suspend operator fun invoke(
        requests: Flow<Q>,
        timeout: Duration = deadline,
    ): R = link.callStream(method, requests, timeout)
}

package dev.tpp.link.ports

import dev.tpp.link.Link
import dev.tpp.link.Method
import dev.tpp.link.call
import kotlin.time.Duration

/**
 * The calling side of a unary call (generator.md 12.5): the member is the operation itself, so that a service reads
 * `configureReporting(...)`. Holds no state: it calls the typed function of the link.
 *
 * @param Q the type of the request
 * @param R the type of the reply
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 * @param deadline the default timeout of [invoke]: the deadline of the method in the table
 */
public class UnaryCaller<Q : Any, R : Any>(
    private val link: Link,
    private val method: Method<Q, R>,
    private val deadline: Duration,
) {
    /**
     * Encodes [request], calls the method and returns the decoded reply. A final status other than OK throws
     * [dev.tpp.link.CallFailed]; a reply that cannot be decoded, [dev.tpp.link.DecodeFailed]; the other failures are
     * those of [Link.call].
     *
     * @param request the request
     * @param timeout the deadline of the call, by default the deadline of the method in the table: the wait for the
     *   reply, counted from this call.
     */
    public suspend operator fun invoke(
        request: Q,
        timeout: Duration = deadline,
    ): R = link.call(method, request, timeout)
}

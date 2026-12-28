package dev.tpp.link.ports

import dev.tpp.link.ClientStreamMethod
import dev.tpp.link.Link
import dev.tpp.link.serve
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow

/**
 * The serving side of a call with a stream of requests and one reply (generator.md 12.5). Holds no state: it calls
 * [serve] of the link.
 *
 * @param Q the type of each request item
 * @param R the type of the reply
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 */
public class ClientStreamCallee<Q : Any, R : Any>(
    private val link: Link,
    private val method: ClientStreamMethod<Q, R>,
) {
    /**
     * Serves the method: [handler] collects the request items once, which consumes them, and returns the reply. The
     * rules of [serve] for a [ClientStreamMethod] apply. A second serve of the same id throws
     * [IllegalArgumentException].
     *
     * @param handler what to do with a call
     * @return the job of the serving: cancel it to stop
     */
    public fun serve(handler: suspend (Flow<Q>) -> R): Job = link.serve(method, handler)
}

package dev.tpp.link.ports

import dev.tpp.link.Link
import dev.tpp.link.ServerStreamMethod
import dev.tpp.link.serve
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow

/**
 * The serving side of a call with one request and a stream of replies (generator.md 12.5). Holds no state: it calls
 * [serve] of the link.
 *
 * @param Q the type of the request
 * @param R the type of each reply item
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 */
public class ServerStreamCallee<Q : Any, R : Any>(
    private val link: Link,
    private val method: ServerStreamMethod<Q, R>,
) {
    /**
     * Serves the method: [handler] gets the decoded request and returns the reply items as a flow, which is collected
     * here and sent item by item. The rules of [serve] for a [ServerStreamMethod] apply. A second serve of the same
     * id throws [IllegalArgumentException].
     *
     * @param handler what to do with a call
     * @return the job of the serving: cancel it to stop
     */
    public fun serve(handler: suspend (Q) -> Flow<R>): Job = link.serve(method, handler)
}

package dev.tpp.link.ports

import dev.tpp.link.BidiStreamMethod
import dev.tpp.link.Link
import dev.tpp.link.serve
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow

/**
 * The serving side of a call with a stream of requests and a stream of replies (generator.md 12.5). Holds no state:
 * it calls [serve] of the link.
 *
 * @param Q the type of each request item
 * @param R the type of each reply item
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 */
public class BidiStreamCallee<Q : Any, R : Any>(
    private val link: Link,
    private val method: BidiStreamMethod<Q, R>,
) {
    /**
     * Serves the method: [handler] gets the request items as a flow and returns the reply items as a flow; both are
     * used from the coroutine of the call. The rules of [serve] for a [BidiStreamMethod] apply. A second serve of the
     * same id throws [IllegalArgumentException].
     *
     * @param handler what to do with a call
     * @return the job of the serving: cancel it to stop
     */
    public fun serve(handler: suspend (Flow<Q>) -> Flow<R>): Job = link.serve(method, handler)
}

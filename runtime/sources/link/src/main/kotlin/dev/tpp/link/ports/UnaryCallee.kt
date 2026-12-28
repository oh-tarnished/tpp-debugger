package dev.tpp.link.ports

import dev.tpp.link.Link
import dev.tpp.link.Method
import dev.tpp.link.serve
import kotlinx.coroutines.Job

/**
 * The serving side of a unary call (generator.md 12.5). Holds no state: it calls [serve] of the link.
 *
 * @param Q the type of the request
 * @param R the type of the reply
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 */
public class UnaryCallee<Q : Any, R : Any>(
    private val link: Link,
    private val method: Method<Q, R>,
) {
    /**
     * Serves the method: [handler] gets the decoded request and returns the reply (the rules of [Link.serve]); a
     * request that cannot be decoded is answered INVALID_ARGUMENT and the handler does not run. The job that is
     * returned stops the serving when cancelled. A second serve of the same id throws [IllegalArgumentException].
     *
     * @param handler what to do with a call
     * @return the job of the serving: cancel it to stop
     */
    public fun serve(handler: suspend (Q) -> R): Job = link.serve(method, handler)
}

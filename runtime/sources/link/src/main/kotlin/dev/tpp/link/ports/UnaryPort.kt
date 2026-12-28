package dev.tpp.link.ports

import dev.tpp.link.Link
import dev.tpp.link.Method
import kotlinx.coroutines.Job
import kotlin.time.Duration

/**
 * Both sides of a unary call (generator.md 12.5, role=both): [invoke] calls and [serve] serves. It is a [UnaryCaller]
 * and a [UnaryCallee] over one method.
 *
 * @param Q the type of the request
 * @param R the type of the reply
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 * @param deadline the default timeout of [invoke]: the deadline of the method in the table
 */
public class UnaryPort<Q : Any, R : Any>(
    link: Link,
    method: Method<Q, R>,
    private val deadline: Duration,
) {
    private val caller = UnaryCaller(link, method, deadline)
    private val callee = UnaryCallee(link, method)

    /**
     * Calls the method; see [UnaryCaller.invoke]. [timeout] is the deadline of the whole call, by default the
     * deadline of the method in the table.
     */
    public suspend operator fun invoke(
        request: Q,
        timeout: Duration = deadline,
    ): R = caller(request, timeout)

    /** Serves the method; see [UnaryCallee.serve]. */
    public fun serve(handler: suspend (Q) -> R): Job = callee.serve(handler)
}

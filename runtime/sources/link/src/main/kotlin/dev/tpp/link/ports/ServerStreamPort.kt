package dev.tpp.link.ports

import dev.tpp.link.Link
import dev.tpp.link.ServerStreamMethod
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * Both sides of a call with one request and a stream of replies (generator.md 12.5, role=both): [invoke] calls and
 * [serve] serves. It is a [ServerStreamCaller] and a [ServerStreamCallee] over one method.
 *
 * @param Q the type of the request
 * @param R the type of each reply item
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 * @param deadline the default timeout of [invoke]: the deadline of the method in the table
 */
public class ServerStreamPort<Q : Any, R : Any>(
    link: Link,
    method: ServerStreamMethod<Q, R>,
    private val deadline: Duration,
) {
    private val caller = ServerStreamCaller(link, method, deadline)
    private val callee = ServerStreamCallee(link, method)

    /**
     * Calls the method; see [ServerStreamCaller.invoke]. [timeout] is the deadline of the whole call, by default the
     * deadline of the method in the table.
     */
    public operator fun invoke(
        request: Q,
        timeout: Duration = deadline,
    ): Flow<R> = caller(request, timeout)

    /** Serves the method; see [ServerStreamCallee.serve]. */
    public fun serve(handler: suspend (Q) -> Flow<R>): Job = callee.serve(handler)
}

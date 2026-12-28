package dev.tpp.link.ports

import dev.tpp.link.BidiStreamMethod
import dev.tpp.link.Link
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * Both sides of a call with a stream of requests and a stream of replies (generator.md 12.5, role=both): [invoke]
 * calls and [serve] serves. It is a [BidiStreamCaller] and a [BidiStreamCallee] over one method.
 *
 * @param Q the type of each request item
 * @param R the type of each reply item
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 * @param deadline the default timeout of [invoke]: the deadline of the method in the table
 */
public class BidiStreamPort<Q : Any, R : Any>(
    link: Link,
    method: BidiStreamMethod<Q, R>,
    private val deadline: Duration,
) {
    private val caller = BidiStreamCaller(link, method, deadline)
    private val callee = BidiStreamCallee(link, method)

    /**
     * Calls the method; see [BidiStreamCaller.invoke]. [timeout] is the deadline of the whole call, by default the
     * deadline of the method in the table.
     */
    public operator fun invoke(
        requests: Flow<Q>,
        timeout: Duration = deadline,
    ): Flow<R> = caller(requests, timeout)

    /** Serves the method; see [BidiStreamCallee.serve]. */
    public fun serve(handler: suspend (Flow<Q>) -> Flow<R>): Job = callee.serve(handler)
}

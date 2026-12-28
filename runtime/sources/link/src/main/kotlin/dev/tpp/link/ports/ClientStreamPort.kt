package dev.tpp.link.ports

import dev.tpp.link.ClientStreamMethod
import dev.tpp.link.Link
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * Both sides of a call with a stream of requests and one reply (generator.md 12.5, role=both): [invoke] calls and
 * [serve] serves. It is a [ClientStreamCaller] and a [ClientStreamCallee] over one method.
 *
 * @param Q the type of each request item
 * @param R the type of the reply
 * @param link the link; it is borrowed, never closed here
 * @param method the method: id, channel and codecs
 * @param deadline the default timeout of [invoke]: the deadline of the method in the table
 */
public class ClientStreamPort<Q : Any, R : Any>(
    link: Link,
    method: ClientStreamMethod<Q, R>,
    private val deadline: Duration,
) {
    private val caller = ClientStreamCaller(link, method, deadline)
    private val callee = ClientStreamCallee(link, method)

    /**
     * Calls the method; see [ClientStreamCaller.invoke]. [timeout] is the deadline of the whole call, by default the
     * deadline of the method in the table.
     */
    public suspend operator fun invoke(
        requests: Flow<Q>,
        timeout: Duration = deadline,
    ): R = caller(requests, timeout)

    /** Serves the method; see [ClientStreamCallee.serve]. */
    public fun serve(handler: suspend (Flow<Q>) -> R): Job = callee.serve(handler)
}

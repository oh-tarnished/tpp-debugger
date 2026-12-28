package dev.tpp.link

import dev.tpp.link.core.LinkStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/*
 * The typed layer of api.md section 1.3: extension functions of Link in its own package, so that they are found by
 * "import dev.tpp.link.*" and a call reads link.publish(topic, value). They use only what Link makes public, apart from
 * its table of subscriptions (internal). Decode failures: see [Codec].
 */

/**
 * Encodes [value] with the codec of [topic] and publishes it on its channel and id; see [Link.publish] for what a
 * best-effort and an [acknowledged] publish wait for and throw. A failure of the codec's encode reaches the caller.
 */
public suspend fun <T : Any> Link.publish(
    topic: Topic<T>,
    value: T,
    acknowledged: Boolean = false,
) {
    publish(topic.channel, topic.id, topic.codec.encode(value), acknowledged) // Q189
}

/**
 * The messages published on [topic], decoded, as a cold flow: each collector has its own bounded queue (see
 * [Link.subscribe]). The decoding runs on the owner of the link, once for each collector, before the message is
 * queued. A payload that cannot be decoded is never emitted and the flow goes on (it does not throw): the collector
 * counts as one that did not take the message. When every collector of the topic failed to decode it, the peer gets ACK
 * MALFORMED (a best-effort publish is dropped); when one could decode it but its queue was full, BUSY; when one took
 * it, OK, so a raw [Link.subscribe] of the same topic, which cannot fail, makes the answer OK (Q180, Q183).
 */
public fun <T : Any> Link.subscribe(topic: Topic<T>): Flow<T> =
    registry.flowOf(topic.channel, topic.id) { topic.codec.decodeOrFail(it.payload) } // Q180, Q183

/**
 * Encodes [request], calls [method] and returns the decoded reply; [timeout] and the failures are those of
 * [Link.call]. A REPLY with status 0 that cannot be decoded throws [DecodeFailed], not [CallFailed]: the call
 * completed and the handler ran once (Q182). A non-zero status of the callee is [CallFailed], its detail not decoded.
 */
public suspend fun <Q : Any, R : Any> Link.call(
    method: Method<Q, R>,
    request: Q,
    timeout: Duration,
): R = method.reply.decodeOrFail(call(method.channel, method.id, method.request.encode(request), timeout)) // Q182

/**
 * Serves [method]: [handler] gets the decoded request and returns the reply, which is encoded; the rules of
 * [Link.serve] apply (own coroutine, [CallFailed] gives its status, another exception INTERNAL, cancelled by CANCEL or
 * expiry). A request that cannot be decoded is answered with the status INVALID_ARGUMENT and the handler does not run;
 * a reply that cannot be encoded makes the call end INTERNAL (Q181).
 */
public fun <Q : Any, R : Any> Link.serve(
    method: Method<Q, R>,
    handler: suspend (Q) -> R,
): Job =
    serve(method.channel, method.id) { request ->
        val value =
            runCatching { method.request.decodeOrFail(request.payload) } // Q181
                .getOrElse { throw if (it is DecodeFailed) CallFailed(LinkStatus.INVALID_ARGUMENT) else it }
        method.reply.encode(handler(value))
    }

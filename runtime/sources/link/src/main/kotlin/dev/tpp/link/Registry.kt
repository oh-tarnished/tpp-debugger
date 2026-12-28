package dev.tpp.link

import dev.tpp.link.core.LinkMessage
import dev.tpp.link.core.LinkRequest
import dev.tpp.link.core.LinkResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.concurrent.atomic.AtomicInteger

private const val CHANNEL_SHIFT = 16

/** The local key of a topic or method: its channel and id. */
internal fun routeKey(
    channel: Int,
    id: Int,
): Int = (channel shl CHANNEL_SHIFT) or id

/** A copy of [this] with a payload of its own. */
private fun LinkMessage.copy(): LinkMessage = LinkMessage(channel, id, acknowledged, payload.copyOf())

/** What one collector did with a message (see [Subscription.offer]). */
internal enum class Offer { TAKEN, FULL, REJECTED }

/**
 * One collector of [Link.subscribe]: its own bounded queue of [capacity] elements, so that a slow collector never
 * blocks the owner. A message is turned into the element [E] by [transform] on the owner, before it is queued; a
 * transform that throws means the collector cannot decode the message (Q180), and the message is not queued. Only the
 * owner queues, so the room that [hasRoom] reports stays until the next [offer]; the collector only makes more.
 */
internal class Subscription<E : Any>(
    val key: Int,
    private val capacity: Int,
    private val transform: (LinkMessage) -> E,
) {
    private val queue: Channel<E> = Channel(Channel.UNLIMITED)
    private val queued = AtomicInteger()

    /** True when the next [offer] finds a place. */
    val hasRoom: Boolean get() = queued.get() < capacity

    /** Queues [message] without suspending: TAKEN, FULL (the queue has no room) or REJECTED (it cannot be decoded). */
    fun offer(message: LinkMessage): Offer {
        val element = runCatching { transform(message) }
        val failure = element.exceptionOrNull()
        if (failure is Error) throw failure
        return when {
            failure != null -> Offer.REJECTED
            !hasRoom -> Offer.FULL
            else -> enqueue(element.getOrThrow())
        }
    }

    private fun enqueue(element: E): Offer {
        queued.incrementAndGet()
        if (queue.trySend(element).isSuccess) return Offer.TAKEN
        queued.decrementAndGet() // the queue is closed: the collector has gone
        return Offer.FULL
    }

    /** The next element, suspending until there is one; null when the queue was closed without a cause. */
    suspend fun next(): E? {
        val received = queue.receiveCatching()
        received.exceptionOrNull()?.let { throw it }
        return received.getOrNull()?.also { queued.decrementAndGet() }
    }

    /** Closes the queue: its elements are still read, then [next] gives null, or throws [cause] if there is one. */
    fun close(cause: Throwable? = null) {
        queue.close(cause)
    }
}

/** The handler of [Link.serve] and the job that unregisters it and scopes the coroutines of its calls. */
internal class Handler(
    val job: Job,
    val scope: CoroutineScope,
    val streaming: Boolean,
    val run: suspend (LinkRequest) -> ByteArray,
)

/**
 * The local tables of subscriptions and handlers (v1 has no subscribe message: the tables are local, spec 7.2). They
 * are read by the owner, inside the callbacks of the core, and changed by any coroutine, so each is an immutable map
 * that is replaced under a lock.
 */
internal class Registry(
    private val capacity: Int,
) {
    private val lock = Any()

    @Volatile private var subscriptions: Map<Int, List<Subscription<*>>> = emptyMap()

    @Volatile private var handlers: Map<Int, Handler> = emptyMap()

    @Volatile private var closedWith: LinkException? = null

    /** Starts a subscription for a collector. */
    fun <E : Any> subscribe(
        channel: Int,
        id: Int,
        transform: (LinkMessage) -> E,
    ): Subscription<E> =
        Subscription(routeKey(channel, id), capacity, transform).also { sub ->
            synchronized(lock) {
                val cause = closedWith
                if (cause != null) {
                    sub.close(cause)
                } else {
                    subscriptions = subscriptions + (sub.key to (subscriptions[sub.key].orEmpty() + sub))
                }
            }
        }

    /** Ends a subscription and closes its queue. */
    fun unsubscribe(sub: Subscription<*>) {
        synchronized(lock) {
            val rest = subscriptions[sub.key].orEmpty() - sub
            subscriptions = if (rest.isEmpty()) subscriptions - sub.key else subscriptions + (sub.key to rest)
        }
        sub.close()
    }

    /**
     * Offers a message to every collector; each one gets a copy of its own (no two share mutable bytes). NO_HANDLER if
     * there is none (Q63). An acknowledged message is all or none (generator.md 12.8): when any collector has no room
     * it is offered to nobody and answered BUSY, so the peer sends it again to all, none loses it and none gets it
     * twice; the slowest collector delays the acknowledgement for all, and one that never reads ends the publish
     * RESOURCE_EXHAUSTED at the peer. A best-effort message goes to each collector that has room; a full one loses
     * its copy only. The answer is OK if one took it, else BUSY if one could decode it but is full, else
     * INVALID_ARGUMENT (ACK MALFORMED) because every collector failed to decode it (Q180).
     */
    fun deliver(message: LinkMessage): LinkResult {
        val subs = subscriptions[routeKey(message.channel, message.id)].orEmpty()
        if (subs.isNotEmpty() && message.acknowledged && subs.any { !it.hasRoom }) return LinkResult.BUSY
        val offers = subs.mapIndexed { i, sub -> sub.offer(if (i < subs.lastIndex) message.copy() else message) }
        return if (subs.isEmpty()) {
            LinkResult.NO_HANDLER
        } else if (Offer.TAKEN in offers) {
            LinkResult.OK
        } else if (Offer.FULL in offers) {
            LinkResult.BUSY
        } else {
            LinkResult.INVALID_ARGUMENT
        }
    }

    /** The messages of [channel] and [id] as a cold flow of the elements that [transform] makes of them. */
    fun <E : Any> flowOf(
        channel: Int,
        id: Int,
        transform: (LinkMessage) -> E,
    ): Flow<E> =
        flow {
            val subscription = subscribe(channel, id, transform)
            try {
                while (true) emit(subscription.next() ?: break)
            } finally {
                unsubscribe(subscription)
            }
        }

    /** Registers the handler of a method; one handler per channel and id. */
    fun serve(
        channel: Int,
        id: Int,
        handler: Handler,
    ) {
        val key = routeKey(channel, id)
        synchronized(lock) {
            require(key !in handlers) { "channel $channel id $id is already served" }
            handlers = handlers + (key to handler)
        }
        handler.job.invokeOnCompletion {
            synchronized(lock) { if (handlers[key] === handler) handlers = handlers - key }
        }
    }

    /** The handler of a method, or null. */
    fun handlerFor(
        channel: Int,
        id: Int,
    ): Handler? = handlers[routeKey(channel, id)]

    /** The link is closed: every collector ends with [cause], every handler is cancelled. */
    fun closeAll(cause: LinkException) {
        closedWith = cause
        subscriptions.values.flatten().forEach { it.close(cause) }
        handlers.values.forEach { it.job.cancel(CancellationException("the link is closed", cause)) }
    }
}

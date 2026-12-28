package dev.tpp.link.ports

import dev.tpp.link.Link
import dev.tpp.link.Topic
import dev.tpp.link.subscribe
import kotlinx.coroutines.flow.Flow

/**
 * The subscribing side of one topic (generator.md 12.5). Holds no state: it calls [subscribe] of the link.
 *
 * @param T the type of the message
 * @param link the link; it is borrowed, never closed here
 * @param topic the topic: id, channel and codec
 */
public class TopicSubscriber<T : Any>(
    private val link: Link,
    private val topic: Topic<T>,
) {
    /**
     * The messages of the topic, decoded, as a cold flow with a queue of its own for each collector; a payload that
     * cannot be decoded is skipped (see [Link.subscribe]).
     */
    public fun subscribe(): Flow<T> = link.subscribe(topic)
}

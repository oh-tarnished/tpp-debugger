package dev.tpp.link.ports

import dev.tpp.link.Link
import dev.tpp.link.Topic
import kotlinx.coroutines.flow.Flow

/**
 * Both sides of one topic: [invoke] publishes and [subscribe] collects (generator.md 12.5, role=both). It is a
 * [TopicPublisher] and a [TopicSubscriber] over one topic.
 *
 * @param T the type of the message
 * @param link the link; it is borrowed, never closed here
 * @param topic the topic: id, channel and codec
 * @param acknowledged true for a topic that the table makes acknowledged
 */
public class TopicPort<T : Any>(
    link: Link,
    topic: Topic<T>,
    acknowledged: Boolean = false,
) {
    private val publisher = TopicPublisher(link, topic, acknowledged)
    private val subscriber = TopicSubscriber(link, topic)

    /** Publishes [value]; see [TopicPublisher.invoke]. */
    public suspend operator fun invoke(value: T): Unit = publisher(value)

    /** The messages of the topic as a cold flow; see [TopicSubscriber.subscribe]. */
    public fun subscribe(): Flow<T> = subscriber.subscribe()
}

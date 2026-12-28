package dev.tpp.link.ports

import dev.tpp.link.Link
import dev.tpp.link.Topic
import dev.tpp.link.publish

/**
 * The publishing side of one topic (generator.md 12.5): the member itself is the operation, so that a service reads
 * `thermometer.publishReading(request)`. Holds no state: it calls [publish] of the link.
 *
 * @param T the type of the message
 * @param link the link; it is borrowed, never closed here
 * @param topic the topic: id, channel and codec
 * @param acknowledged true for a topic that the table makes acknowledged: [invoke] then returns after the final ACK
 */
public class TopicPublisher<T : Any>(
    private val link: Link,
    private val topic: Topic<T>,
    private val acknowledged: Boolean = false,
) {
    /**
     * Encodes [value] and publishes it. A best-effort topic returns when the core has taken the message; an
     * acknowledged one returns after its final ACK. The failures are those of [Link.publish].
     */
    public suspend operator fun invoke(value: T) {
        link.publish(topic, value, acknowledged)
    }
}

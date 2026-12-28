package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.engine.control.Control

/** The application's sends of the channel layer: publish (spec 7.1) and ping (spec 8.5). */
internal class AppOps(
    private val publisher: Publisher,
    private val control: Control,
) : AppChannels {
    override fun publish(
        channel: Int,
        id: Int,
        acknowledged: Boolean,
        payload: ByteArray,
        nowMs: Long,
    ): LinkResult = publisher.publish(channel, id, acknowledged, payload)

    override fun ping(nowMs: Long): LinkResult = control.ping()
}

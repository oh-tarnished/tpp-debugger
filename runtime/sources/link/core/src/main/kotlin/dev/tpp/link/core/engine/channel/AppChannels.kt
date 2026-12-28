package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.LinkResult

/**
 * The sends of the application that the channel layer carries: publish (spec 7.1, 6.7) and ping (8.5). A layer that
 * is not written answers NOT_OPEN. The calls layer adds call, cancel and reply here.
 */
internal interface AppChannels {
    /** Queues a publish, or answers with the local rejection of spec 6.7; [nowMs] is the time of the entry point. */
    fun publish(
        channel: Int,
        id: Int,
        acknowledged: Boolean,
        payload: ByteArray,
        nowMs: Long,
    ): LinkResult = LinkResult.NOT_OPEN

    /** Queues a PING on channel 0, or answers NOT_OPEN, WOULD_BLOCK (spec 8.5). */
    fun ping(nowMs: Long): LinkResult = LinkResult.NOT_OPEN
}

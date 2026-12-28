package dev.tpp.link.core.engine.call

import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.LinkState
import dev.tpp.link.core.engine.channel.ChannelEnv

internal const val FIRST_ID = 32
internal const val MAX_DEADLINE_MS = 2_097_151
internal const val MAX_REPLY_STATUS = 16

/** The payload of a message that has none, or the detail of a CANCEL: empty. */
internal val EMPTY = ByteArray(0)

/** The local rejections of spec 6.7 that a call and a reply share, in the order of the spec. */
internal class SendChecks(
    private val env: ChannelEnv,
) {
    /**
     * NOT_OPEN, UNKNOWN_ID (only when [id] is given: a reply has no id), TOO_LARGE, NO_CODEC: the first that applies,
     * or null. The caller checks the arguments before and WOULD_BLOCK after.
     */
    fun reject(
        id: Int?,
        payload: ByteArray,
    ): LinkResult? {
        val session = env.session
        val limit = minOf(session.peer.maxMessage, env.limits.maxMessage)
        return when {
            session.state != LinkState.OPEN -> LinkResult.NOT_OPEN
            id != null && id !in FIRST_ID until FIRST_ID + session.agreedNames -> LinkResult.UNKNOWN_ID
            payload.size > limit -> LinkResult.TOO_LARGE
            payload.isNotEmpty() && session.txCodec < 0 -> LinkResult.NO_CODEC
            else -> null
        }
    }

    /**
     * The rejections of an item, an END or an RITEM after "no such call" (spec 6.7): NOT_OPEN, UNSUPPORTED (the
     * stream_window of either side is 0), TOO_LARGE, NO_CODEC; null when none applies. These sends name no id.
     */
    fun rejectStream(payload: ByteArray): LinkResult? {
        val session = env.session
        val limit = minOf(session.peer.maxMessage, env.limits.maxMessage)
        return when {
            session.state != LinkState.OPEN -> LinkResult.NOT_OPEN
            !env.streaming || session.peer.streamWindow == 0 -> LinkResult.UNSUPPORTED
            payload.size > limit -> LinkResult.TOO_LARGE
            payload.isNotEmpty() && session.txCodec < 0 -> LinkResult.NO_CODEC
            else -> null
        }
    }
}

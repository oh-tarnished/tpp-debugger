package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.LinkCompletion
import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.LinkState
import dev.tpp.link.core.packet.MessageKind
import dev.tpp.link.core.packet.PublishHeader

private const val FIRST_ID = 32

/** The result of an acknowledged publish is reported once, with call id 0 and the channel (spec 7.5, Q13). */
private class PublishOwner(
    private val env: ChannelEnv,
) : TxOwner {
    override fun finished(
        message: TxMessage,
        outcome: Int,
    ) {
        val completion = LinkCompletion(0, message.channel, completionStatus(outcome), ByteArray(0))
        env.reporter.callback { it.onResult(completion) }
    }
}

/** Publish (spec 7.1, 6.7): the local rejections in their order, then WOULD_BLOCK, then the message is accepted. */
internal class Publisher(
    private val env: ChannelEnv,
    private val senders: ChannelSenders,
) {
    private val owner = PublishOwner(env)

    /** Queues a publish of [payload] on [channel] with topic [id]; the result is that of spec 6.7. */
    fun publish(
        channel: Int,
        id: Int,
        acknowledged: Boolean,
        payload: ByteArray,
    ): LinkResult {
        val rejected = reject(channel, id, payload)
        return when {
            rejected != null -> {
                rejected
            }

            blocked(channel, acknowledged) -> {
                env.canSend.blocked()
                LinkResult.WOULD_BLOCK
            }

            else -> {
                env.txSlots.take()
                val header = PublishHeader(id)
                val tracked = if (acknowledged) owner else null
                senders.submit(TxMessage(channel, MessageKind.PUBLISH, acknowledged, header, payload.copyOf(), tracked))
                LinkResult.OK
            }
        }
    }

    /** Invalid argument, NOT_OPEN, UNKNOWN_ID, TOO_LARGE, NO_CODEC: the first that applies, or null. */
    private fun reject(
        channel: Int,
        id: Int,
        payload: ByteArray,
    ): LinkResult? {
        val session = env.session
        val limit = minOf(session.peer.maxMessage, env.limits.maxMessage)
        return when {
            channel !in 1 until env.limits.channels -> LinkResult.INVALID_ARGUMENT
            session.state != LinkState.OPEN -> LinkResult.NOT_OPEN
            id !in FIRST_ID until FIRST_ID + session.agreedNames -> LinkResult.UNKNOWN_ID
            payload.size > limit -> LinkResult.TOO_LARGE
            payload.isNotEmpty() && session.txCodec < 0 -> LinkResult.NO_CODEC
            else -> null
        }
    }

    private fun blocked(
        channel: Int,
        acknowledged: Boolean,
    ): Boolean = (acknowledged && senders.positionTaken(channel)) || !env.txSlots.hasFree
}

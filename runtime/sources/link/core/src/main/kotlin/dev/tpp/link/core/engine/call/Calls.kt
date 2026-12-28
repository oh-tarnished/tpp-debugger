package dev.tpp.link.core.engine.call

import dev.tpp.link.core.CallSide
import dev.tpp.link.core.engine.channel.CallLayer
import dev.tpp.link.core.engine.channel.ChannelEnv
import dev.tpp.link.core.engine.channel.ChannelSenders
import dev.tpp.link.core.engine.channel.TxMessage
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.CancelHeader
import dev.tpp.link.core.packet.MessageHeader
import dev.tpp.link.core.packet.ReplyHeader
import dev.tpp.link.core.packet.RequestHeader
import dev.tpp.link.core.packet.StreamHeader

/**
 * The calls layer (spec 7): the [CallLayer] that the channel layer delivers REQUEST, REPLY, CANCEL and the streaming
 * kinds to, and the call, cancel, reply and streaming operations of the application. The two sides are built when the
 * channel layer calls [attach].
 */
internal class Calls : CallLayer {
    /** The issued calls: call, cancel and the request stream. */
    lateinit var caller: Caller
        private set

    /** The served calls: reply and the reply stream. */
    lateinit var callee: Callee
        private set

    private lateinit var rx: StreamRx

    override fun attach(
        env: ChannelEnv,
        senders: ChannelSenders,
    ) {
        caller = Caller(env, senders)
        callee = Callee(env, senders)
        rx = StreamRx(env, caller.table, callee.table)
    }

    override fun admitRequest(header: RequestHeader): Int? = callee.admit(header)

    override fun admitStream(header: StreamHeader): Int? = rx.admit(header)

    override fun abandoned(header: RequestHeader) = callee.abandoned(header)

    override fun deliver(
        channel: Int,
        header: MessageHeader,
        payload: ByteArray,
        nowMs: Long,
    ): Int =
        when (header) {
            is RequestHeader -> callee.deliver(channel, header, payload, nowMs)
            is ReplyHeader -> caller.onReply(header, payload)
            is CancelHeader -> callee.cancelled(header.callId)
            is StreamHeader -> rx.deliver(channel, header, payload)
            else -> AckStatus.UNSUPPORTED
        }

    override fun sessionEnded() {
        caller.sessionEnded()
        callee.sessionEnded()
    }

    /** Whether the open issued call (CALLER) or served call (CALLEE) [callId] has credit for one more item; a read. */
    fun hasCredit(
        side: CallSide,
        callId: Int,
    ): Boolean =
        if (side == CallSide.CALLER) {
            val entry = caller.table.openCall(callId)
            entry != null && entry.stream.hasCredit
        } else {
            val entry = callee.table.handling(callId)
            entry != null && entry.stream.hasCredit
        }

    override fun waitingForPosition(channel: Int) = caller.waitingForPosition(channel) || callee.waiting(channel)

    /** The waiting message that takes the freed position: a CANCEL, then the grants, then an END (spec 5.5). */
    override fun nextForPosition(channel: Int): TxMessage? =
        caller.nextCancel(channel)
            ?: caller.streams.nextGrant(channel)
            ?: callee.streams.nextGrant(channel)
            ?: caller.streams.nextEnd(channel)
}

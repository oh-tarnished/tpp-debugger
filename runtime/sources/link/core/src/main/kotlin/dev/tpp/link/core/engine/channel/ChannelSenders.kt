package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.packet.DataPacket

/** The senders of every channel (spec 5.5 item 4): which DATA packet goes next, and what a session loss does. */
internal class ChannelSenders(
    private val env: ChannelEnv,
) {
    /** The acknowledged senders, by channel. */
    val acknowledged: List<AckSender> = List(env.limits.channels) { AckSender(env, it) }

    /** The handlers of the ACKs of each channel. */
    val acks: List<AckAcks> = acknowledged.map { AckAcks(env, it) }

    /** The best-effort senders, by channel. */
    val bestEffort: List<BeSender> = List(env.limits.channels) { BeSender(env) }

    /** True when an acknowledged send on [channel] would block: a message is in flight or another waits (spec 6.7). */
    fun positionTaken(channel: Int) = acknowledged[channel].flight != null || env.calls.waitingForPosition(channel)

    /** The position of [channel] may be free: gives it to the message that waits for it (a CANCEL, a grant, an END). */
    fun offerPosition(channel: Int) {
        val sender = acknowledged[channel]
        if (sender.flight == null) env.calls.nextForPosition(channel)?.let { sender.accept(it) }
    }

    /** Accepts [message] into the sender of its channel (the caller has checked the room). */
    fun submit(message: TxMessage) {
        if (message.acknowledged) {
            acknowledged[message.channel].accept(message)
        } else {
            bestEffort[message.channel].accept(message)
        }
    }

    /** The DATA packet of the lowest channel that has one ready (spec 5.5 item 4), or null. */
    fun takeData(nowMs: Long): DataPacket? = acknowledged.indices.firstNotNullOfOrNull { takeFrom(it, nowMs) }

    /** The largest packet size kept for a message that uses it, 0 for none (spec 4.2). */
    fun largestKept(): Int = maxOf(acknowledged.maxOf { it.keptSize() }, bestEffort.maxOf { it.keptSize() })

    /** The session ended: acknowledged messages fail (UNAVAILABLE), best-effort ones are dropped. */
    fun endSession() {
        bestEffort.forEach { it.endSession() }
        acknowledged.forEach { it.endSession() }
    }

    /** One channel: (a) a repeat of the acknowledged message, (b) the best-effort message, (c) the acknowledged one. */
    private fun takeFrom(
        channel: Int,
        nowMs: Long,
    ): DataPacket? {
        val ack = acknowledged[channel]
        val be = bestEffort[channel]
        return when {
            ack.ready() && ack.repeating -> ack.take(nowMs)
            be.ready() -> be.take()
            ack.ready() -> ack.take(nowMs)
            else -> null
        }
    }
}

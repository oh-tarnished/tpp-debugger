package dev.tpp.link.core.engine.call

import dev.tpp.link.core.engine.channel.ChannelSenders
import dev.tpp.link.core.engine.channel.OUTCOME_LOST
import dev.tpp.link.core.engine.channel.TxMessage
import dev.tpp.link.core.engine.channel.TxOwner
import dev.tpp.link.core.packet.CancelHeader
import dev.tpp.link.core.packet.MessageKind

/**
 * The CANCELs of spec 7.4. A CANCEL is built from its call entry and needs no transmit slot; it takes the in-flight
 * position of its channel as soon as that is free, and waits here until then. The entry is freed when the CANCEL has
 * its final ACK (BUSY follows spec 6.6).
 */
internal class CancelQueue(
    private val senders: ChannelSenders,
    private val table: IssuedTable,
) {
    private val waiting = ArrayDeque<TxMessage>()

    private val owner =
        object : TxOwner {
            override fun finished(
                message: TxMessage,
                outcome: Int,
            ) {
                if (outcome != OUTCOME_LOST) table.byCancel(message)?.free()
            }
        }

    /** Makes the CANCEL of [entry]: it goes to its channel at once if the position is free, else it waits. */
    fun enqueue(entry: IssuedEntry) {
        val header = CancelHeader(entry.callId)
        val message = TxMessage(entry.channel, MessageKind.CANCEL, true, header, EMPTY, owner)
        message.needsSlot = false
        entry.cancel = message
        if (senders.acknowledged[entry.channel].flight == null && !isWaiting(entry.channel)) {
            senders.submit(message)
        } else {
            waiting.addLast(message)
        }
    }

    /** True when a CANCEL waits for the position of [channel]. */
    fun isWaiting(channel: Int): Boolean = waiting.any { it.channel == channel }

    /** The CANCEL that takes the position of [channel] now, or null; the order of several is not specified. */
    fun next(channel: Int): TxMessage? = waiting.firstOrNull { it.channel == channel }?.also { waiting.remove(it) }

    /** The session ended: no CANCEL is sent. */
    fun clear() = waiting.clear()
}

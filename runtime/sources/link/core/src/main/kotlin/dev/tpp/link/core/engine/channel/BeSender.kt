package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.packet.DataPacket

private const val SEQ_MASK = 255

/** A best-effort message waiting in its transmit slot: its seq, the next payload offset, the packet size kept. */
internal class BeEntry(
    val message: TxMessage,
    val seq: Int,
) {
    var offset = 0
    var packetSize = 0
}

/**
 * The sender of best-effort messages of one channel (spec 5.5, 6.1): the messages go out in the order they were
 * accepted, one at a time; nothing is kept after the last packet is taken. Each holds a transmit slot until then.
 */
internal class BeSender(
    private val env: ChannelEnv,
) {
    private val queue = ArrayDeque<BeEntry>()
    private var nextSeq = 0

    /** Takes the next best-effort sequence number (a CLOSE uses it too). */
    fun takeSeq(): Int {
        val seq = nextSeq
        nextSeq = (nextSeq + 1) and SEQ_MASK
        return seq
    }

    /** Accepts [message] (the caller has taken its transmit slot). */
    fun accept(message: TxMessage) {
        queue.addLast(BeEntry(message, takeSeq()))
    }

    /** True when a packet of a best-effort message can be taken. */
    fun ready(): Boolean = queue.isNotEmpty()

    /** Takes the next packet of the first message; after its last packet the slot is free and CAN_SEND is due. */
    fun take(): DataPacket {
        val entry = queue.first()
        if (entry.packetSize == 0) entry.packetSize = env.packetSize(entry.message)
        val cut = Cutter.cut(entry.message, entry.seq, entry.offset, entry.packetSize)
        entry.offset = cut.end
        if (cut.end >= entry.message.payload.size) {
            queue.removeFirst()
            env.txSlots.release()
            env.canSend.freed()
        }
        return cut.packet
    }

    /** The packet size kept for the message whose packets are being taken (spec 4.2), else 0. */
    fun keptSize(): Int {
        val entry = queue.firstOrNull()?.takeIf { it.packetSize > 0 }
        return if (entry == null) 0 else entry.packetSize + env.overhead(entry.message)
    }

    /** The session ended: the messages are dropped with no completion, and the numbers restart. */
    fun endSession() {
        queue.clear()
        nextSeq = 0
    }
}

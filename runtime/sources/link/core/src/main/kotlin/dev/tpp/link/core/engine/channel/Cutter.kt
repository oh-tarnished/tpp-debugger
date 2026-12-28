package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.Fragment
import dev.tpp.link.core.packet.MessageHeaders
import dev.tpp.link.core.packet.Varint

private const val FIXED = 3

/** One packet of a message and the end offset of the payload it carries. */
internal class Cut(
    val packet: DataPacket,
    val end: Int,
)

/** Cuts a message into packets of at most S bytes (spec 3.2, 6.1): whole if it fits, else filled fragments. */
internal object Cutter {
    /** The packet of [message] from payload offset [offset] (0 for a whole message), for packet size [size]. */
    fun cut(
        message: TxMessage,
        seq: Int,
        offset: Int,
        size: Int,
    ): Cut {
        val head = headerBytes(message)
        val total = message.payload.size
        return when {
            offset == 0 && FIXED + head.size + total <= size -> make(message, seq, null, head + message.payload, total)
            offset == 0 -> first(message, seq, head, size)
            else -> next(message, seq, offset, size)
        }
    }

    private fun headerBytes(message: TxMessage): ByteArray {
        val header = message.header ?: return ByteArray(0)
        return ByteArray(MessageHeaders.size(header)).also { MessageHeaders.write(header, it, 0) }
    }

    private fun first(
        message: TxMessage,
        seq: Int,
        head: ByteArray,
        size: Int,
    ): Cut {
        val total = message.payload.size
        val room = size - FIXED - Varint.size(0) - Varint.size(total) - head.size
        val length = minOf(room, total)
        val body = head + message.payload.copyOfRange(0, length)
        return make(message, seq, Fragment(0, total), body, length)
    }

    private fun next(
        message: TxMessage,
        seq: Int,
        offset: Int,
        size: Int,
    ): Cut {
        val room = size - FIXED - Varint.size(offset)
        val end = offset + minOf(room, message.payload.size - offset)
        return make(message, seq, Fragment(offset), message.payload.copyOfRange(offset, end), end)
    }

    private fun make(
        message: TxMessage,
        seq: Int,
        fragment: Fragment?,
        body: ByteArray,
        end: Int,
    ): Cut = Cut(DataPacket(message.channel, message.kind, message.acknowledged, seq, fragment, body), end)
}

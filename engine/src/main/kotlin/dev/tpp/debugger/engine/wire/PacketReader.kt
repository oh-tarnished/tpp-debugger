package dev.tpp.debugger.engine.wire

import dev.tpp.link.core.TransportFacts
import dev.tpp.link.core.frame.CrcTrailer
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.FinalAck
import dev.tpp.link.core.packet.HeaderResult
import dev.tpp.link.core.packet.HelloPacket
import dev.tpp.link.core.packet.MessageHeader
import dev.tpp.link.core.packet.PacketCodec
import dev.tpp.link.core.packet.ParseResult

/** What one unit on the wire turned out to be. */
sealed interface Seen {
    /** A side opens a session. [again] when it is the same packet as before. */
    class Hello(
        /** The packet. */
        val packet: HelloPacket,
        /** Whether it was sent before. */
        val again: Boolean,
    ) : Seen

    /** A whole message: its header, its payload, and how many [packets] and bytes ([size]) carried it. */
    class Message(
        /** The channel. */
        val channel: Int,
        /** The sequence number. */
        val seq: Int,
        /** Whether the sender waits for a receipt. */
        val receipt: Boolean,
        /** The header. */
        val header: MessageHeader,
        /** The payload. */
        val payload: ByteArray,
        /** How many packets it took. */
        val packets: Int,
        /** All bytes on the wire. */
        val size: Int,
    ) : Seen

    /** The other side got the message [seq] of [channel], or refused it ([status] is not 0). */
    class Receipt(
        /** The channel. */
        val channel: Int,
        /** The sequence number. */
        val seq: Int,
        /** The status, 0 when all is well. */
        val status: Int,
    ) : Seen

    /** A packet that was sent before. */
    data object Again : Seen

    /** A packet that is nothing to show by itself: a part of a message, or housekeeping. */
    data object Quiet : Seen

    /** Bytes that are no packet of Link; [reason] says why. */
    class Unreadable(
        /** Why, in the word of the specification. */
        val reason: String,
    ) : Seen
}

/** Reads the units of one direction, and puts messages of several packets together again. */
class PacketReader(
    facts: TransportFacts,
) {
    private class Building(
        val first: DataPacket,
        val header: MessageHeader,
        val total: Int,
        var payload: ByteArray,
        var packets: Int,
        var size: Int,
    )

    private val trailer = if (facts.integrity && facts.ordered) 0 else CrcTrailer.SIZE
    private val last = HashMap<Int, ByteArray>()
    private val building = HashMap<Int, Building>()

    /** Forgets everything: a new session starts. */
    fun reset() {
        last.clear()
        building.clear()
    }

    /** What [unit] is. */
    fun read(unit: ByteArray): Seen = parse(unit, unit.size - trailer, unit.size)

    /** What the packet [inside] a sealed one of [size] bytes is; the sealed one alone has the trailer of the binding. */
    fun readInside(
        inside: ByteArray,
        size: Int,
    ): Seen = parse(inside, inside.size, size)

    /** The size on the wire of a packet of [length] bytes. */
    fun onTheWire(length: Int): Int = length + trailer

    private fun parse(
        unit: ByteArray,
        length: Int,
        size: Int,
    ): Seen {
        if (length <= 0) return Seen.Unreadable("TOO_SHORT")
        return when (val result = PacketCodec.parse(unit, 0, length, allowSealed = true)) {
            is ParseResult.Dropped -> Seen.Unreadable(result.reason.name)
            is ParseResult.Parsed ->
                when (val packet = result.packet) {
                    is HelloPacket -> Seen.Hello(packet, again(-1, unit))
                    is FinalAck -> Seen.Receipt(packet.channel, packet.seq, packet.status)
                    is DataPacket -> data(packet, unit, size)
                    else -> Seen.Quiet
                }
        }
    }

    private fun again(
        key: Int,
        unit: ByteArray,
    ): Boolean = last.put(key, unit)?.contentEquals(unit) == true

    private fun data(
        packet: DataPacket,
        unit: ByteArray,
        size: Int,
    ): Seen {
        val part = packet.fragment
        val key = packet.channel * 2 + if (packet.receiptWanted()) 1 else 0
        if (again(((part?.offset ?: 0) shl KEY_BITS) + key, unit)) return Seen.Again
        if (part != null && part.offset > 0) return next(key, packet, size)
        val found = packet.readHeader(streaming = true) as? HeaderResult.Found ?: return Seen.Quiet
        val start = Building(packet, found.header, part?.totalLen ?: 0, packet.payload(found.length), 1, size)
        if (part == null || start.payload.size == start.total) return whole(start)
        building[key] = start
        return Seen.Quiet
    }

    private fun next(
        key: Int,
        packet: DataPacket,
        size: Int,
    ): Seen {
        val message = building[key] ?: return Seen.Quiet
        if (message.first.seq != packet.seq || packet.fragment?.offset != message.payload.size) return Seen.Quiet
        message.payload += packet.body
        message.packets++
        message.size += size
        if (message.payload.size < message.total) return Seen.Quiet
        building.remove(key)
        return whole(message)
    }

    private fun whole(message: Building): Seen =
        Seen.Message(
            channel = message.first.channel,
            seq = message.first.seq,
            receipt = message.first.ackReq,
            header = message.header,
            payload = message.payload,
            packets = message.packets,
            size = message.size,
        )

    private fun DataPacket.receiptWanted() = ackReq

    private companion object {
        const val KEY_BITS = 5
    }
}

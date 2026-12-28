package dev.tpp.link.core.packet

import dev.tpp.link.core.frame.CrcTrailer
import dev.tpp.link.core.frame.DropReason

/** The outcome of parsing one packet: the packet, or the drop reason of spec 3.6. */
public sealed interface ParseResult {
    /** The unit is a valid packet. */
    public class Parsed(
        /** The packet. */
        public val packet: Packet,
    ) : ParseResult

    /** The unit is dropped silently and counted under [reason]. */
    public class Dropped(
        /** The drop reason. */
        public val reason: DropReason,
    ) : ParseResult
}

/**
 * What the receiver of a binding with the CRC trailer knows (spec 4.3): the nonce pair for DATA and ACK. [compareData]
 * is false in state CLOSED or HELLO, where no pair is agreed: the trailer is stripped there and only the
 * comparison of a DATA or ACK packet is skipped. A HELLO is always compared, with the zero prefix.
 */
public class CrcCheck(
    /** The peer's nonce: the sender nonce of the prefix when checking. */
    public val peerNonce: UInt,
    /** The own nonce: the receiver nonce of the prefix when checking. */
    public val myNonce: UInt,
    /** True in ESTABLISHED and OPEN. */
    public val compareData: Boolean,
)

/**
 * What a link's receiver knows (spec 3.5): its own max_packet for step 4, the CRC check of its binding, and whether it
 * lets a SEALED packet through, which only a link with a security configuration does (spec 10.2). The CRC covers a
 * SEALED packet whole.
 */
public class ReceiveRules(
    /** The own max_packet: a longer packet is OVERSIZE. */
    public val ownMaxPacket: Int,
    /** The CRC check, or null on a binding without the trailer. */
    public val crc: CrcCheck?,
    /** True at a required side. */
    public val allowSealed: Boolean,
)

/** Parsing and building of packets (spec 3). */
public object PacketCodec {
    /** The result of [build] when the packet does not fit the capacity. */
    public const val NO_FIT: Int = -1

    /**
     * The checks of spec 3.5 step 2 on the control byte: EMPTY_FRAME for a unit of zero length, BAD_FORMAT, then
     * BAD_TYPE; null if the control byte is fine. It needs no CRC prefix. Type 3 (SEALED, spec 3.7) is BAD_TYPE unless
     * [allowSealed]: only a link with a security configuration lets it through (spec 10.2).
     */
    public fun checkControl(
        bytes: ByteArray,
        offset: Int,
        length: Int,
        allowSealed: Boolean = false,
    ): DropReason? {
        val control = if (length > 0) u8(bytes, offset) else 0
        return when {
            length == 0 -> DropReason.EMPTY_FRAME
            (control ushr FORMAT_SHIFT) != 0 -> DropReason.BAD_FORMAT
            ((control ushr NIBBLE_BITS) and TYPE_MASK) == TYPE_SEALED && !allowSealed -> DropReason.BAD_TYPE
            else -> null
        }
    }

    /**
     * Parses the [length] bytes at [offset] as one packet, after framing and CRC removal: step 2 (control byte), then
     * step 5 (by type; the first failure decides). The size check of step 4 is [receive]'s. A SEALED packet
     * ([allowSealed]) is checked for a reserved flag bit only (spec 3.5 step 5); the other checks are the security
     * layer's.
     */
    public fun parse(
        bytes: ByteArray,
        offset: Int = 0,
        length: Int = bytes.size - offset,
        allowSealed: Boolean = false,
    ): ParseResult {
        val early = checkControl(bytes, offset, length, allowSealed)
        return when {
            early != null -> dropped(early)
            ((u8(bytes, offset) ushr NIBBLE_BITS) and TYPE_MASK) == TYPE_SEALED -> parseSealed(bytes, offset, length)
            ((u8(bytes, offset) ushr NIBBLE_BITS) and TYPE_MASK) == TYPE_HELLO -> parseHello(bytes, offset, length)
            ((u8(bytes, offset) ushr NIBBLE_BITS) and TYPE_MASK) == TYPE_DATA -> parseData(bytes, offset, length)
            else -> parseAck(bytes, offset, length)
        }
    }

    /**
     * All receive checks on one unit of a datagram binding or one decoded stream frame, in the order of spec 3.5:
     * step 1 (a zero-length unit), step 2, step 3 (CRC, when [crc] is not null: under 5 bytes, then the comparison),
     * step 4 (longer than [ownMaxPacket] after CRC removal: OVERSIZE) and step 5. The states of step 6 are the
     * caller's.
     */
    public fun receive(
        unit: ByteArray,
        offset: Int,
        length: Int,
        ownMaxPacket: Int,
        crc: CrcCheck?,
    ): ParseResult = receive(unit, offset, length, ReceiveRules(ownMaxPacket, crc, allowSealed = false))

    /** [receive] with the rules of the link: its own max_packet, the CRC trailer, and whether SEALED packets pass. */
    public fun receive(
        unit: ByteArray,
        offset: Int,
        length: Int,
        rules: ReceiveRules,
    ): ParseResult {
        val crc = rules.crc
        val early = checkControl(unit, offset, length, rules.allowSealed) ?: crcDrop(unit, offset, length, crc)
        val packetLength = if (crc == null) length else length - CrcTrailer.SIZE
        return when {
            early != null -> dropped(early)
            packetLength > rules.ownMaxPacket -> dropped(DropReason.OVERSIZE)
            else -> parse(unit, offset, packetLength, rules.allowSealed)
        }
    }

    private fun parseSealed(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    ): ParseResult =
        if ((u8(bytes, offset) and NIBBLE_MASK) != 0) {
            dropped(DropReason.RESERVED_FLAG)
        } else {
            ParseResult.Parsed(SealedPacket(bytes.copyOfRange(offset, offset + length)))
        }

    private fun crcDrop(
        unit: ByteArray,
        offset: Int,
        length: Int,
        crc: CrcCheck?,
    ): DropReason? {
        val isHello = ((u8(unit, offset) ushr NIBBLE_BITS) and TYPE_MASK) == TYPE_HELLO
        val ok =
            when {
                crc == null -> true
                length <= CrcTrailer.SIZE -> false
                isHello -> CrcTrailer.matches(0u, 0u, unit, offset, length)
                crc.compareData -> CrcTrailer.matches(crc.peerNonce, crc.myNonce, unit, offset, length)
                else -> true
            }
        return if (ok) null else DropReason.CRC
    }

    /** The size in bytes of [packet] as built, without CRC trailer or framing. */
    public fun sizeOf(packet: Packet): Int = encodedSize(packet)

    /**
     * Builds [packet] at [offset] of [out] if it fits in [capacity] bytes and returns its size, else [NO_FIT]. The
     * fields of a packet are in range by construction, except a HELLO that is not [HelloPacket.isValid]: that is an
     * [IllegalArgumentException].
     */
    public fun build(
        packet: Packet,
        out: ByteArray,
        offset: Int,
        capacity: Int,
    ): Int {
        val size = encodedSize(packet)
        require(offset + minOf(size, capacity) <= out.size) { "out is smaller than the capacity" }
        return if (size > capacity) {
            NO_FIT
        } else {
            writePacket(packet, out, offset)
            size
        }
    }

    /** Builds [packet] into a new array of exactly its size, or returns null if it is longer than [capacity]. */
    public fun toBytes(
        packet: Packet,
        capacity: Int = Int.MAX_VALUE,
    ): ByteArray? {
        val size = encodedSize(packet)
        return if (size > capacity) null else ByteArray(size).also { writePacket(packet, it, 0) }
    }
}

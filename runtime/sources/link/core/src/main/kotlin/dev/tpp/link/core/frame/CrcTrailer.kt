package dev.tpp.link.core.frame

private const val BITS_PER_BYTE = 8
private const val BYTE_MASK = 0xFF

/** The 4-byte CRC trailer of spec 4.3: the CRC as a u32 little-endian after the packet. */
public object CrcTrailer {
    /** The size of the trailer in bytes. */
    public const val SIZE: Int = 4

    /**
     * Writes the trailer of the [length] packet bytes at [offset] of [buffer] right after them and returns the new
     * length. The prefix is the nonce of the [sender] then that of the [receiver].
     */
    public fun append(
        sender: UInt,
        receiver: UInt,
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        val crc = Crc32.computeWithNonces(sender, receiver, buffer, offset, length).toInt()
        for (i in 0 until SIZE) {
            buffer[offset + length + i] = (crc ushr (BITS_PER_BYTE * i)).toByte()
        }
        return length + SIZE
    }

    /**
     * True when the last 4 bytes of the [length]-byte unit at [offset] are the CRC of the bytes before them, with
     * the prefix [sender] then [receiver]. A unit shorter than the trailer never matches.
     */
    public fun matches(
        sender: UInt,
        receiver: UInt,
        unit: ByteArray,
        offset: Int,
        length: Int,
    ): Boolean {
        val body = length - SIZE
        var stored = 0
        for (i in 0 until SIZE) {
            stored = stored or ((unit[offset + body + i].toInt() and BYTE_MASK) shl (BITS_PER_BYTE * i))
        }
        return body >= 0 && Crc32.computeWithNonces(sender, receiver, unit, offset, body).toInt() == stored
    }
}

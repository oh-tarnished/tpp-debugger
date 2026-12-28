package dev.tpp.link.core.frame

private const val TABLE_SIZE = 256
private const val BITS_PER_BYTE = 8
private const val BYTE_MASK = 0xFF
private const val BYTE_MASK_U: UInt = 0xFFu
private const val NONCE_BYTES = 4
private const val POLY_REFLECTED: Int = 0xEDB88320u.toInt()

/**
 * CRC-32/ISO-HDLC (spec 4.3: poly 04C11DB7 reflected, init and xorout FFFFFFFF, the CRC of zlib), computed
 * over a prefix and then a range of bytes. The table has 256 entries.
 */
public object Crc32 {
    /** The state before the first byte (all ones); a result is the state xor-ed with [INITIAL] again. */
    public const val INITIAL: Int = -1

    private val table: IntArray =
        IntArray(TABLE_SIZE) { index ->
            var crc = index
            repeat(BITS_PER_BYTE) {
                crc = if ((crc and 1) != 0) (crc ushr 1) xor POLY_REFLECTED else crc ushr 1
            }
            crc
        }

    private fun step(
        crc: Int,
        byte: Int,
    ): Int = table[(crc xor byte) and BYTE_MASK] xor (crc ushr BITS_PER_BYTE)

    /** Feeds [length] bytes of [data] from [offset] into the running state [crc] and returns the new state. */
    public fun update(
        crc: Int,
        data: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        var state = crc
        for (i in offset until offset + length) {
            state = step(state, data[i].toInt())
        }
        return state
    }

    /** The CRC of [prefix] followed by [length] bytes of [data] from [offset], as the u32 value. */
    public fun compute(
        prefix: ByteArray,
        data: ByteArray,
        offset: Int,
        length: Int,
    ): UInt {
        val state = update(update(INITIAL, prefix, 0, prefix.size), data, offset, length)
        return (state xor INITIAL).toUInt()
    }

    /**
     * The CRC of the 8-byte prefix [sender] then [receiver] (each u32 little-endian, spec 4.3) followed by a range
     * of [data]. A HELLO uses 0 and 0.
     */
    public fun computeWithNonces(
        sender: UInt,
        receiver: UInt,
        data: ByteArray,
        offset: Int,
        length: Int,
    ): UInt {
        var state = feedNonce(INITIAL, sender)
        state = feedNonce(state, receiver)
        return (update(state, data, offset, length) xor INITIAL).toUInt()
    }

    private fun feedNonce(
        crc: Int,
        nonce: UInt,
    ): Int {
        var state = crc
        var rest = nonce
        repeat(NONCE_BYTES) {
            state = step(state, (rest and BYTE_MASK_U).toInt())
            rest = rest shr BITS_PER_BYTE
        }
        return state
    }
}

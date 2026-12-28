package dev.tpp.link.core.packet

private const val GROUP_BITS = 7
private const val GROUP_MASK = 0x7F
private const val CONTINUE = 0x80
private const val LENGTH_SHIFT = 32
private const val VALUE_MASK = 0xFFFFFFFFL

/**
 * Unsigned LEB128 varints (spec 1). A read returns one Long: the length in bytes in the high 32 bits and the value
 * in the low 32 bits, or a negative error: [TRUNCATED] or [INVALID]. The value of the fields of Link is below 2^21.
 */
public object Varint {
    /** The input ended inside the varint, before its maximum length. */
    public const val TRUNCATED: Long = -1L

    /** The varint is not minimal, reaches its maximum length with the continuation bit set, or is out of range. */
    public const val INVALID: Long = -2L

    /** The number of bytes of the minimal encoding of [value]. */
    public fun size(value: Int): Int {
        var length = 1
        var rest = value ushr GROUP_BITS
        while (rest != 0) {
            length++
            rest = rest ushr GROUP_BITS
        }
        return length
    }

    /** Writes [value] (not negative) at [offset] of [dst], minimal, and returns its length. */
    public fun write(
        value: Int,
        dst: ByteArray,
        offset: Int,
    ): Int {
        var rest = value
        var index = offset
        while (rest >= CONTINUE) {
            dst[index++] = ((rest and GROUP_MASK) or CONTINUE).toByte()
            rest = rest ushr GROUP_BITS
        }
        dst[index++] = rest.toByte()
        return index - offset
    }

    /** Reads a varint of at most [maxLength] bytes from [offset], not beyond [end] (exclusive). */
    public fun read(
        src: ByteArray,
        offset: Int,
        end: Int,
        maxLength: Int,
    ): Long {
        var value = 0L
        var result = TRUNCATED
        var index = 0
        while (result == TRUNCATED && index < maxLength && offset + index < end) {
            val byte = src[offset + index].toInt() and BYTE_MASK
            value = value or ((byte and GROUP_MASK).toLong() shl (GROUP_BITS * index))
            index++
            result =
                when {
                    (byte and CONTINUE) != 0 && index < maxLength -> TRUNCATED
                    (byte and CONTINUE) != 0 || (index > 1 && byte == 0) -> INVALID
                    else -> (index.toLong() shl LENGTH_SHIFT) or value
                }
        }
        return result
    }

    /** Turns a successful [result] whose value is not in [min]..[max] into [INVALID]; an error stays as it is. */
    public fun checked(
        result: Long,
        min: Int,
        max: Int,
    ): Long = if (result >= 0 && valueOf(result) !in min..max) INVALID else result

    /** The value of a successful [result]. */
    public fun valueOf(result: Long): Int = (result and VALUE_MASK).toInt()

    /** The length in bytes of a successful [result]. */
    public fun lengthOf(result: Long): Int = (result ushr LENGTH_SHIFT).toInt()
}

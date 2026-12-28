package dev.tpp.link.core.frame

private const val MAX_RUN = 254
private const val MAX_CODE = 255
private const val BYTE_MASK = 0xFF
private const val ZERO: Byte = 0

/** COBS encoder and decoder of spec 4.4 on byte ranges (no delimiter). */
public object Cobs {
    /** The result of [decode] for input that is not valid COBS. */
    public const val ERROR: Int = -1

    /** The encoded length of [length] bytes: length + ceil(length / 254), and 1 for length 0. */
    public fun encodedSize(length: Int): Int = length + maxOf(1, (length + MAX_RUN - 1) / MAX_RUN)

    /**
     * Encodes [srcLength] bytes of [src] from [srcOffset] into [dst] from [dstOffset], canonically (spec 4.4), and
     * returns the encoded length. [dst] must have room for [encodedSize] bytes.
     */
    public fun encode(
        src: ByteArray,
        srcOffset: Int,
        srcLength: Int,
        dst: ByteArray,
        dstOffset: Int,
    ): Int {
        require(dst.size - dstOffset >= encodedSize(srcLength)) { "dst is too small for the encoding" }
        var read = 0
        var write = dstOffset
        var more = true
        while (more) {
            var run = 0
            while (run < MAX_RUN && read + run < srcLength && src[srcOffset + read + run] != ZERO) {
                run++
            }
            dst[write] = (run + 1).toByte()
            System.arraycopy(src, srcOffset + read, dst, write + 1, run)
            write += run + 1
            read += run
            more =
                when {
                    run == MAX_RUN -> {
                        read < srcLength
                    }

                    read < srcLength -> {
                        read++ // the zero that ends the run is consumed, also when it is the last byte
                        true
                    }

                    else -> {
                        false
                    }
                }
        }
        return write - dstOffset
    }

    /**
     * Decodes [srcLength] bytes of [src] from [srcOffset] into [dst] from [dstOffset] and returns the decoded
     * length, or [ERROR]. [dst] must have room for [srcLength] bytes (a decode is never longer than its input).
     * Any input the rules of spec 4.4 accept is accepted, non-canonical ones too; a 00 byte anywhere in the input,
     * as a code byte or as a data byte, is an error.
     */
    public fun decode(
        src: ByteArray,
        srcOffset: Int,
        srcLength: Int,
        dst: ByteArray,
        dstOffset: Int,
    ): Int {
        require(dst.size - dstOffset >= srcLength) { "dst is too small for the decoding" }
        val end = srcOffset + srcLength
        var read = srcOffset
        var write = if (containsZero(src, srcOffset, end)) ERROR else dstOffset // Q1: a 00 anywhere is an error
        while (read < end && write != ERROR) {
            val code = src[read].toInt() and BYTE_MASK
            if (code == 0 || end - read - 1 < code - 1) {
                write = ERROR
            } else {
                System.arraycopy(src, read + 1, dst, write, code - 1)
                write += code - 1
                read += code
                if (code < MAX_CODE && read < end) {
                    dst[write++] = ZERO
                }
            }
        }
        return if (write == ERROR) ERROR else write - dstOffset
    }

    private fun containsZero(
        src: ByteArray,
        from: Int,
        end: Int,
    ): Boolean = (from until end).any { src[it] == ZERO }
}

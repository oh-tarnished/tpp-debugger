package dev.tpp.link.core.frame

private const val MAX_RUN = 254

/** The stream frame of spec 4.4: COBS(content), then one 00, with an extra 00 in front in two cases. */
public object StreamFrames {
    /** The delimiter byte. */
    public const val DELIMITER: Byte = 0

    /** A frame taken this many ms or more after the previous one gets the extra 00 in front (spec 4.4). */
    public const val IDLE_GAP_MS: Long = 100

    /** The CRC trailer that a binding with a CRC adds to the packet inside the frame (spec 4.3). */
    public const val CRC_SIZE: Int = CrcTrailer.SIZE

    /**
     * Fmax of spec 4.4: the largest frame (code bytes, not the delimiter) of a receiver whose largest content is
     * [maxContent] bytes (own max_packet, plus [CRC_SIZE] with a CRC): n + ceil(n / 254).
     */
    public fun maxFrame(maxContent: Int): Int = maxContent + (maxContent + MAX_RUN - 1) / MAX_RUN

    /** The size of the unit for [contentLength] bytes of content: the frame, its delimiter, the extra 00 if asked. */
    public fun unitSize(
        contentLength: Int,
        leadingZero: Boolean,
    ): Int = Cobs.encodedSize(contentLength) + (if (leadingZero) 2 else 1)

    /**
     * Writes the unit of the [length] bytes of content at [offset] of [content] to [dst] from index 0: an extra 00 if
     * [leadingZero], COBS(content) and the delimiter. Returns the unit size; [dst] needs room for [unitSize] bytes.
     */
    public fun writeUnit(
        content: ByteArray,
        offset: Int,
        length: Int,
        leadingZero: Boolean,
        dst: ByteArray,
    ): Int {
        val start = if (leadingZero) 1 else 0
        if (leadingZero) {
            dst[0] = DELIMITER
        }
        val encoded = Cobs.encode(content, offset, length, dst, start)
        dst[start + encoded] = DELIMITER
        return start + encoded + 1
    }
}

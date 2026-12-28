package dev.tpp.link.core.packet

private const val ID_MAX_LENGTH = 2
private const val DEADLINE_MAX_LENGTH = 3

/** Reading and writing of the message headers of spec 7.1. */
public object MessageHeaders {
    /** The size in bytes of [header] as written. */
    public fun size(header: MessageHeader): Int =
        when (header) {
            is PublishHeader -> Varint.size(header.id)
            is RequestHeader -> Varint.size(header.id) + U16_SIZE + Varint.size(header.deadlineMs)
            is ReplyHeader -> U16_SIZE + 1
            is CancelHeader -> U16_SIZE
            is StreamHeader -> StreamHeaderCodec.size(header)
        }

    /** Writes [header] at [offset] of [dst] and returns its size. */
    public fun write(
        header: MessageHeader,
        dst: ByteArray,
        offset: Int,
    ): Int {
        when (header) {
            is PublishHeader -> {
                Varint.write(header.id, dst, offset)
            }

            is RequestHeader -> {
                val idLength = Varint.write(header.id, dst, offset)
                putU16(dst, offset + idLength, header.callId)
                Varint.write(header.deadlineMs, dst, offset + idLength + U16_SIZE)
            }

            is ReplyHeader -> {
                putU16(dst, offset, header.callId)
                dst[offset + U16_SIZE] = header.status.toByte()
            }

            is CancelHeader -> {
                putU16(dst, offset, header.callId)
            }

            is StreamHeader -> {
                StreamHeaderCodec.write(header, dst, offset)
            }
        }
        return size(header)
    }

    /** The body of a first or whole DATA packet: the header (none on channel 0) and then the [payload]. */
    public fun body(
        header: MessageHeader?,
        payload: ByteArray,
    ): ByteArray {
        val headerSize = if (header == null) 0 else size(header)
        val body = ByteArray(headerSize + payload.size)
        if (header != null) {
            write(header, body, 0)
        }
        System.arraycopy(payload, 0, body, headerSize, payload.size)
        return body
    }

    /**
     * Reads the header of [kind] from [offset] up to [end] (exclusive). An unknown kind is
     * [HeaderResult.UnsupportedKind] (spec 5.4 step 4), any error in a known header is [HeaderResult.Malformed]
     * (step 5): a cut-off, non-minimal, too long or out-of-range varint, id 0, call_id 0, deadline 0. The kinds 4 to 8
     * of streaming calls are known only when [streaming] is true (the own stream_window is not 0, spec 7.7); else they
     * are unknown like the kinds above them.
     */
    public fun read(
        kind: Int,
        src: ByteArray,
        offset: Int,
        end: Int,
        streaming: Boolean = false,
    ): HeaderResult =
        when {
            kind == MessageKind.PUBLISH -> readPublish(src, offset, end)
            kind == MessageKind.REQUEST -> readRequest(src, offset, end)
            kind == MessageKind.REPLY -> readReply(src, offset, end)
            kind == MessageKind.CANCEL -> readCancel(src, offset, end)
            streaming && kind in MessageKind.ITEM..MessageKind.RGRANT -> StreamHeaderCodec.read(kind, src, offset, end)
            else -> HeaderResult.UnsupportedKind
        }

    private fun readId(
        src: ByteArray,
        offset: Int,
        end: Int,
    ): Long = Varint.checked(Varint.read(src, offset, end, ID_MAX_LENGTH), 1, MAX_ID)

    private fun readCallId(
        src: ByteArray,
        offset: Int,
        end: Int,
    ): Int = if (end - offset >= U16_SIZE) u16(src, offset) else 0

    private fun readPublish(
        src: ByteArray,
        offset: Int,
        end: Int,
    ): HeaderResult {
        val id = readId(src, offset, end)
        return if (id < 0) {
            HeaderResult.Malformed
        } else {
            HeaderResult.Found(PublishHeader(Varint.valueOf(id)), Varint.lengthOf(id))
        }
    }

    private fun readRequest(
        src: ByteArray,
        offset: Int,
        end: Int,
    ): HeaderResult {
        val id = readId(src, offset, end)
        val callPos = offset + if (id < 0) 0 else Varint.lengthOf(id)
        val callId = if (id < 0) 0 else readCallId(src, callPos, end)
        val deadline =
            if (callId == 0) {
                Varint.INVALID
            } else {
                Varint.checked(Varint.read(src, callPos + U16_SIZE, end, DEADLINE_MAX_LENGTH), 1, MAX_DEADLINE_MS)
            }
        return if (deadline < 0) {
            HeaderResult.Malformed
        } else {
            val header = RequestHeader(Varint.valueOf(id), callId, Varint.valueOf(deadline))
            HeaderResult.Found(header, callPos + U16_SIZE + Varint.lengthOf(deadline) - offset)
        }
    }

    private fun readReply(
        src: ByteArray,
        offset: Int,
        end: Int,
    ): HeaderResult {
        val callId = readCallId(src, offset, end) // Q2: call_id 0 is MALFORMED in REPLY and CANCEL too
        return if (callId == 0 || end - offset < U16_SIZE + 1) {
            HeaderResult.Malformed
        } else {
            HeaderResult.Found(ReplyHeader(callId, u8(src, offset + U16_SIZE)), U16_SIZE + 1)
        }
    }

    private fun readCancel(
        src: ByteArray,
        offset: Int,
        end: Int,
    ): HeaderResult {
        val callId = readCallId(src, offset, end)
        return if (callId == 0) HeaderResult.Malformed else HeaderResult.Found(CancelHeader(callId), U16_SIZE)
    }
}

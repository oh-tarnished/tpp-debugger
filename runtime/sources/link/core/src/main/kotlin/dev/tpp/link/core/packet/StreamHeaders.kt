package dev.tpp.link.core.packet

private const val LIMIT_MAX = 255

/** The message headers of the streaming kinds (spec 7.1, 7.7): every one names its call by [callId], 1..65535. */
public sealed interface StreamHeader : MessageHeader {
    /** The call id. */
    public val callId: Int
}

/** ITEM header: one message of the request stream of call [callId]; the payload is the item. */
public data class ItemHeader(
    /** The call id. */
    override val callId: Int,
) : StreamHeader {
    init {
        require(callId in 1..MAX_CALL_ID) { "call_id out of range" }
    }

    override val kind: Int get() = MessageKind.ITEM
}

/** END header: the request stream of call [callId] is complete; the payload must be empty. */
public data class EndHeader(
    /** The call id. */
    override val callId: Int,
) : StreamHeader {
    init {
        require(callId in 1..MAX_CALL_ID) { "call_id out of range" }
    }

    override val kind: Int get() = MessageKind.END
}

/** RITEM header: one message of the reply stream of call [callId]; the payload is the item. */
public data class RitemHeader(
    /** The call id. */
    override val callId: Int,
) : StreamHeader {
    init {
        require(callId in 1..MAX_CALL_ID) { "call_id out of range" }
    }

    override val kind: Int get() = MessageKind.RITEM
}

/** GRANT header: the callee lets the caller send items until it has sent [limit] (mod 256); no payload. */
public data class GrantHeader(
    /** The call id. */
    override val callId: Int,
    /** The count that the sender of the request stream may reach, as a u8. */
    public val limit: Int,
) : StreamHeader {
    init {
        require(callId in 1..MAX_CALL_ID && limit in 0..LIMIT_MAX) { "out of range" }
    }

    override val kind: Int get() = MessageKind.GRANT
}

/** RGRANT header: the caller lets the callee send reply items until it has sent [limit] (mod 256); no payload. */
public data class RgrantHeader(
    /** The call id. */
    override val callId: Int,
    /** The count that the sender of the reply stream may reach, as a u8. */
    public val limit: Int,
) : StreamHeader {
    init {
        require(callId in 1..MAX_CALL_ID && limit in 0..LIMIT_MAX) { "out of range" }
    }

    override val kind: Int get() = MessageKind.RGRANT
}

/** True for the headers that have no payload (spec 7.1): a CANCEL, an END, a GRANT and an RGRANT. */
internal fun MessageHeader.hasNoPayload(): Boolean =
    this is CancelHeader || this is EndHeader || this is GrantHeader || this is RgrantHeader

/** Reading and writing of the headers of the streaming kinds. */
internal object StreamHeaderCodec {
    private const val CALL_ID_SIZE = 2
    private const val LIMIT_SIZE = 3

    /** The size in bytes of [header] as written. */
    fun size(header: StreamHeader) = if (header is GrantHeader || header is RgrantHeader) LIMIT_SIZE else CALL_ID_SIZE

    /** Writes [header] at [offset] of [dst]. */
    fun write(
        header: StreamHeader,
        dst: ByteArray,
        offset: Int,
    ) {
        putU16(dst, offset, header.callId)
        when (header) {
            is GrantHeader -> dst[offset + CALL_ID_SIZE] = header.limit.toByte()
            is RgrantHeader -> dst[offset + CALL_ID_SIZE] = header.limit.toByte()
            else -> Unit
        }
    }

    /** The header of a streaming [kind] (4..8) read from [offset] up to [end], or [HeaderResult.Malformed]. */
    fun read(
        kind: Int,
        src: ByteArray,
        offset: Int,
        end: Int,
    ): HeaderResult {
        val callId = if (end - offset >= CALL_ID_SIZE) u16(src, offset) else 0
        val grant = kind == MessageKind.GRANT || kind == MessageKind.RGRANT
        val room = end - offset >= if (grant) CALL_ID_SIZE + 1 else CALL_ID_SIZE
        if (callId == 0 || !room) return HeaderResult.Malformed
        val limit = if (grant) u8(src, offset + CALL_ID_SIZE) else 0
        val header: StreamHeader =
            when (kind) {
                MessageKind.ITEM -> ItemHeader(callId)
                MessageKind.END -> EndHeader(callId)
                MessageKind.RITEM -> RitemHeader(callId)
                MessageKind.GRANT -> GrantHeader(callId, limit)
                else -> RgrantHeader(callId, limit)
            }
        return HeaderResult.Found(header, size(header))
    }
}

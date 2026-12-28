package dev.tpp.link.core.packet

internal const val MAX_ID = 16383
internal const val MAX_CALL_ID = 65535
internal const val MAX_DEADLINE_MS = 2097151
internal const val MAX_REPLY_STATUS = 255
private const val FIRST_RESERVED_STATUS = 17
private const val STATUS_UNKNOWN = 2

/** The kind nibble of DATA on channels 1..15 (spec 7.1). On channel 0 the same nibble is the opcode (8.5). */
public object MessageKind {
    /** PUBLISH: id, payload. */
    public const val PUBLISH: Int = 0

    /** REQUEST: id, call_id, deadline_ms, payload. */
    public const val REQUEST: Int = 1

    /** REPLY: call_id, status, payload. */
    public const val REPLY: Int = 2

    /** CANCEL: call_id, no payload. */
    public const val CANCEL: Int = 3

    /** ITEM: call_id, one message of the request stream (spec 7.7). */
    public const val ITEM: Int = 4

    /** END: call_id, no payload; closes the request stream. */
    public const val END: Int = 5

    /** RITEM: call_id, one message of the reply stream. */
    public const val RITEM: Int = 6

    /** GRANT: call_id, limit u8, no payload; the callee's credit for the request stream. */
    public const val GRANT: Int = 7

    /** RGRANT: call_id, limit u8, no payload; the caller's credit for the reply stream. */
    public const val RGRANT: Int = 8
}

/** The message header of a first (or whole) DATA packet on channels 1..15 (spec 7.1). */
public sealed interface MessageHeader {
    /** The kind nibble of this header. */
    public val kind: Int
}

/** PUBLISH header: the topic [id], 1..16383. */
public data class PublishHeader(
    /** The topic id. */
    public val id: Int,
) : MessageHeader {
    init {
        require(id in 1..MAX_ID) { "id out of range" }
    }

    override val kind: Int get() = MessageKind.PUBLISH
}

/** REQUEST header: method [id] 1..16383, [callId] 1..65535, relative [deadlineMs] 1..2097151. */
public data class RequestHeader(
    /** The method id. */
    public val id: Int,
    /** The call id. */
    public val callId: Int,
    /** The deadline in ms, relative. */
    public val deadlineMs: Int,
) : MessageHeader {
    init {
        require(id in 1..MAX_ID && callId in 1..MAX_CALL_ID && deadlineMs in 1..MAX_DEADLINE_MS) { "out of range" }
    }

    override val kind: Int get() = MessageKind.REQUEST
}

/** REPLY header: [callId] 1..65535 and [status] 0..255 (a google.rpc.Code; 17..255 is reserved). */
public data class ReplyHeader(
    /** The call id. */
    public val callId: Int,
    /** The status as it arrived. */
    public val status: Int,
) : MessageHeader {
    init {
        require(callId in 1..MAX_CALL_ID && status in 0..MAX_REPLY_STATUS) { "out of range" }
    }

    override val kind: Int get() = MessageKind.REPLY

    /** The status as the receiver reports it: a reserved status 17..255 is UNKNOWN (2), spec 7.1. */
    public val reportedStatus: Int get() = if (status >= FIRST_RESERVED_STATUS) STATUS_UNKNOWN else status
}

/** CANCEL header: the [callId] 1..65535; the payload must be empty. */
public data class CancelHeader(
    /** The call id. */
    public val callId: Int,
) : MessageHeader {
    init {
        require(callId in 1..MAX_CALL_ID) { "call_id out of range" }
    }

    override val kind: Int get() = MessageKind.CANCEL
}

/** What [MessageHeaders.read] and [DataPacket.readHeader] find (spec 5.4 steps 4 and 5). */
public sealed interface HeaderResult {
    /** A valid header of [length] bytes. */
    public data class Found(
        /** The header. */
        public val header: MessageHeader,
        /** Its length in bytes. */
        public val length: Int,
    ) : HeaderResult

    /** There is no header: channel 0, or a continuation fragment. The whole body is payload. */
    public object NoHeader : HeaderResult

    /** The kind is unknown or reserved (9..15, and 4..8 at a side with no streaming): the answer is UNSUPPORTED. */
    public object UnsupportedKind : HeaderResult

    /** Any error in the header (step 5): the answer is MALFORMED. This is not BAD_VARINT or TRUNCATED. */
    public object Malformed : HeaderResult
}

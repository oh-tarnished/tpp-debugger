package dev.tpp.link.core

/**
 * A status that ends a call or an acknowledged publish: the numbers of google.rpc.Code (spec section 7.5).
 *
 * @property code the google.rpc.Code number, 0..16
 */
public enum class LinkStatus(
    public val code: Int,
) {
    /** Done. */
    OK(code = 0),

    /** The caller cancelled. */
    CANCELLED(code = 1),

    /** A REPLY carried a status of 17..255 (reserved). */
    UNKNOWN(code = 2),

    /** The peer: too large or malformed. */
    INVALID_ARGUMENT(code = 3),

    /** No reply before the deadline. */
    DEADLINE_EXCEEDED(code = 4),

    /** google.rpc.Code 5; a callee may reply with it. */
    NOT_FOUND(code = 5),

    /** google.rpc.Code 6; a callee may reply with it. */
    ALREADY_EXISTS(code = 6),

    /** google.rpc.Code 7; a callee may reply with it. */
    PERMISSION_DENIED(code = 7),

    /** The peer stayed BUSY. */
    RESOURCE_EXHAUSTED(code = 8),

    /** The peer answered NOT_OPEN. */
    FAILED_PRECONDITION(code = 9),

    /** google.rpc.Code 10; a callee may reply with it. */
    ABORTED(code = 10),

    /** google.rpc.Code 11; a callee may reply with it. */
    OUT_OF_RANGE(code = 11),

    /** The peer: unknown id, no handler or unsupported. */
    UNIMPLEMENTED(code = 12),

    /** The final ACK status of the peer was 8..15 (reserved). */
    INTERNAL(code = 13),

    /** The session was lost or closed. */
    UNAVAILABLE(code = 14),

    /** google.rpc.Code 15; a callee may reply with it. */
    DATA_LOSS(code = 15),

    /** google.rpc.Code 16; a callee may reply with it. */
    UNAUTHENTICATED(code = 16),
    ;

    /** Lookup of a [LinkStatus] by its number. */
    public companion object {
        /** Returns the status with this [code] (0..16), or null when there is none. */
        public fun fromCode(code: Int): LinkStatus? = entries.firstOrNull { it.code == code }
    }
}

/**
 * The final status of an acknowledged message on the wire (spec section 3.3). It is the argument of the event
 * [LinkEventCode.ESTABLISHED_NOT_OPEN].
 *
 * @property code the number on the wire, 0..7
 */
public enum class AckStatus(
    public val code: Int,
) {
    /** Delivered. */
    OK(code = 0),

    /** No slot, no call entry, or the application refused it now. */
    BUSY(code = 1),

    /** The payload is above the receiver's max_message (64 on channel 0). */
    TOO_LARGE(code = 2),

    /** The id is outside the agreed range or retired. */
    UNKNOWN_ID(code = 3),

    /** An unknown kind, opcode or critical TLV, or a second SETUP. */
    UNSUPPORTED(code = 4),

    /** An application channel before the receiver is receive-ready. */
    NOT_OPEN(code = 5),

    /** A known id that nobody handles. */
    NO_HANDLER(code = 6),

    /** A bad message header. */
    MALFORMED(code = 7),

    /** The Noise read of a SECURE message failed: a wrong key or an altered handshake (spec 10.3). SECURE only. */
    AUTH(code = 8),
    ;

    /** Lookup of an [AckStatus] by its number. */
    public companion object {
        /** Returns the status with this [code] (0..8), or null when there is none. */
        public fun fromCode(code: Int): AckStatus? = entries.firstOrNull { it.code == code }
    }
}

package dev.tpp.link.core

/**
 * The result of a call into the core: [OK], or a negative code of the C contract (api.md section 2). The codes
 * never change value.
 *
 * A handler (see [LinkListener]) returns the same type; "MALFORMED" of the vectors is [INVALID_ARGUMENT] (api.md
 * section 6.1). The C code ABI_MISMATCH (-4) has no meaning on the JVM and is not declared.
 *
 * @property code the number of the C contract
 */
public enum class LinkResult(
    public val code: Int,
) {
    /** Done. As a handler result: accepted. */
    OK(code = 0),

    /** No free slot or entry, or an acknowledged message already in flight; retry after the CAN_SEND event. */
    WOULD_BLOCK(code = -1),

    /** A bad length, channel, flag or deadline. As a handler result: answer MALFORMED (Q6). */
    INVALID_ARGUMENT(code = -2),

    /** The buffer given to `pollSend` is smaller than the wire unit. */
    BUFFER_TOO_SMALL(code = -3),

    /** Not allowed now: called inside a callback that does not allow it. */
    BAD_STATE(code = -5),

    /** The session is not OPEN (channel 0 needs only ESTABLISHED). */
    NOT_OPEN(code = -6),

    /** The id is not usable: above the agreed count, reserved, or the names differ. */
    UNKNOWN_ID(code = -7),

    /** The payload is above the peer's max_message or the own slot size. */
    TOO_LARGE(code = -8),

    /** No codec in common with the peer (a message with a non-empty payload only). */
    NO_CODEC(code = -9),

    /** No such call. */
    NOT_FOUND(code = -10),

    /** As a handler result: refused now; the peer may send it again. */
    BUSY(code = -11),

    /** As a handler result: nobody handles this id. */
    NO_HANDLER(code = -12),

    /** As a handler result: the kind or feature is not supported. */
    UNSUPPORTED(code = -13),
    ;

    /** Lookup of a [LinkResult] by its number. */
    public companion object {
        /** Returns the result with this [code], or null when there is none. */
        public fun fromCode(code: Int): LinkResult? = entries.firstOrNull { it.code == code }
    }
}

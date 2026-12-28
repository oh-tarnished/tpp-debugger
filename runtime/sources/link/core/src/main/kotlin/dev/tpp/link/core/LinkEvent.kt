package dev.tpp.link.core

/**
 * The kind of a session or flow event (api.md section 2, TPP_LINK_EV_*).
 *
 * @property code the number of the C contract
 */
public enum class LinkEventCode(
    public val code: Int,
) {
    /** The session is OPEN; the argument is the agreed id count. */
    OPEN(code = 1),

    /** The session was lost; the argument is the [SessionLostCause] code. Not reported by a local close. */
    SESSION_LOST(code = 2),

    /**
     * A transmit slot, a channel position or a call entry is free again after a send returned WOULD_BLOCK; the
     * argument is 0.
     */
    CAN_SEND(code = 3),

    /** The names tables differ: no application id is usable. */
    NAMES_DIFFER(code = 4),

    /** The schema digests differ; the link continues. */
    SCHEMAS_DIFFER(code = 5),

    /** No common link version (once per peer nonce); the link stays in HELLO. */
    INCOMPATIBLE_VERSION(code = 6),

    /** No common codec; one event; the argument is 0. */
    NO_COMMON_CODEC(code = 7),

    /** ESTABLISHED and never OPEN: a SETUP was refused; the argument is the [AckStatus] code (2, 4 or 7). */
    ESTABLISHED_NOT_OPEN(code = 8),

    /** The caller cancelled a call being served; the argument is the call id. */
    CALL_CANCELLED(code = 9),

    /** The deadline of a call being served passed; the argument is the call id; the entry is freed. */
    CALL_EXPIRED(code = 10),

    /** The END of the request stream of a call being served arrived; the argument is the call id (spec 7.7). */
    REQUEST_END(code = 11),

    /**
     * An RITEM or GRANT of a call being served ended with a final status other than OK; the argument is the call id,
     * [LinkEvent.arg2] the [LinkStatus] code of spec 7.5. The entry stays; the application decides (spec 7.7).
     */
    STREAM_FAILED(code = 12),

    /**
     * A required side's handshake was refused, once in a session; the argument is the [AckStatus] code: UNSUPPORTED,
     * UNKNOWN_ID, MALFORMED, AUTH or TOO_LARGE (spec 8.6, 10.3). The session stays ESTABLISHED until close() or
     * setup_timeout. Only a link with a [SecurityConfig] reports it.
     */
    SECURITY_REFUSED(code = 13),

    /** A required side whose peer's HELLO has the SECURE bit 0, once at ESTABLISHED (spec 8.2 step 3). A hint only. */
    SECURITY_DIFFERS(code = 14),
    ;

    /** Lookup of a [LinkEventCode] by its number. */
    public companion object {
        /** Returns the event with this [code], or null when there is none. */
        public fun fromCode(code: Int): LinkEventCode? = entries.firstOrNull { it.code == code }
    }
}

/**
 * One event given to [LinkListener.onEvent].
 *
 * @property code which event
 * @property arg its argument, as stated at [LinkEventCode]; 0 when the event has none
 * @property arg2 its second argument; 0 unless the event says so ([LinkEventCode.STREAM_FAILED])
 */
public data class LinkEvent(
    public val code: LinkEventCode,
    public val arg: Int = 0,
    public val arg2: Int = 0,
)

package dev.tpp.link.core

/**
 * The state of the session (spec section 8.1).
 *
 * @property code the number of the C contract (TPP_LINK_STATE_*)
 */
public enum class LinkState(
    public val code: Int,
) {
    /** No transport, or closed locally. */
    CLOSED(code = 0),

    /** The handshake is running. */
    HELLO(code = 1),

    /** Alive, control channel only. */
    ESTABLISHED(code = 2),

    /** The application channels work. */
    OPEN(code = 3),
}

/**
 * Why a session was lost (spec section 8.7). There is none for a local close, and none when the state was HELLO.
 *
 * @property code the number of the C contract (TPP_LINK_LOST_*)
 */
public enum class SessionLostCause(
    public val code: Int,
) {
    /** The retries are exhausted. */
    RETRIES(code = 1),

    /** The peer sent CLOSE. */
    CLOSE_RECEIVED(code = 2),

    /** The peer's nonce changed. */
    PEER_RESTART(code = 3),

    /** The transport went down. */
    TRANSPORT_DOWN(code = 4),

    /** ESTABLISHED but not OPEN after setup_timeout. */
    SETUP_TIMEOUT(code = 5),

    /** The unit became smaller than the packet size of a message that uses the old size. */
    MTU(code = 6),

    /** The send counter was used up, or the crypto interface failed when a packet was sealed (spec 3.7, 10.3). */
    SECURITY(code = 7),
    ;

    /** Lookup of a [SessionLostCause] by its number. */
    public companion object {
        /** Returns the cause with this [code] (the argument of [LinkEventCode.SESSION_LOST]), or null if none. */
        public fun fromCode(code: Int): SessionLostCause? = entries.firstOrNull { it.code == code }
    }
}

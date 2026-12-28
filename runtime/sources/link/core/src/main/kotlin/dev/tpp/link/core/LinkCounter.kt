package dev.tpp.link.core

/**
 * The local counters of spec section 3.6: the 20 drop reasons and the 4 of a required side (PLAIN, NO_KEYS, REPLAY,
 * AUTH, spec 3.7), the 7 refused counters, HANDLER_BAD_RESULT and the 7 others, 39 in all; a link without the
 * security configuration never counts the four. The order is that of the C struct (api.md section 2,
 * tpp_link_counters). Counters are u32: they wrap and are never reset by the core.
 */
public enum class LinkCounter {
    /** Units handed to the packet rules (spec section 3.6). */
    PACKETS_IN,

    /** Packets taken, retransmissions included. */
    PACKETS_OUT,

    /** Packets taken again after a retransmission timer expired. */
    RETRANSMITS,

    /** Entries into OPEN. */
    SESSIONS_OPENED,

    /** Session losses, a local close included. */
    SESSIONS_LOST,

    /** Send calls that returned WOULD_BLOCK. */
    WOULD_BLOCK,

    /** Calls completed with DEADLINE_EXCEEDED and served calls freed at their deadline. */
    CALLS_EXPIRED,

    /** A handler result that the core could not use. */
    HANDLER_BAD_RESULT,

    /** Drop: the format of the control byte is wrong. */
    BAD_FORMAT,

    /** Drop: the type of the control byte is wrong. */
    BAD_TYPE,

    /** Drop: a reserved flag bit is set. */
    RESERVED_FLAG,

    /** Drop: the packet is cut off. */
    TRUNCATED,

    /** Drop: a packet-level varint is bad. */
    BAD_VARINT,

    /** Drop: a fragment is inconsistent. */
    BAD_FRAGMENT,

    /** Drop: a HELLO is invalid. */
    BAD_HELLO,

    /** Drop: the CRC trailer is wrong or missing. */
    CRC,

    /** Drop: the COBS decoding failed. */
    COBS,

    /** Drop: a stream frame is longer than Fmax. */
    FRAME_TOO_LONG,

    /** Drop: an empty unit or frame. */
    EMPTY_FRAME,

    /** Drop: the packet is longer than the own max_packet. */
    OVERSIZE,

    /** Drop: DATA or ACK before the session is ESTABLISHED. */
    NOT_ESTABLISHED,

    /** Drop: a duplicate or old sequence number. */
    STALE_SEQ,

    /** Drop: a fragment above the next offset. */
    GAP,

    /** Drop: a best-effort continuation fragment with no slot. */
    NO_SLOT,

    /** Drop: DATA or ACK for a channel this side does not have. */
    NO_CHANNEL,

    /** Drop: an ACK that matches nothing in flight. */
    UNSOLICITED_ACK,

    /** Drop: a progress offset beyond what was sent, or at or above total_len. */
    BAD_ACK,

    /** Drop: a protocol rule is broken (ACKREQ, best-effort fragment on channel 0). */
    PROTOCOL,

    /** Drop: a plain DATA or ACK packet that a required side does not process (spec 3.7); only a required side. */
    PLAIN,

    /** Drop: a SEALED packet at a required side that is not keyed (spec 3.7 check 3). */
    NO_KEYS,

    /** Drop: a SEALED packet whose counter fails the replay window (spec 3.7 check 5). */
    REPLAY,

    /** Drop: a SEALED packet whose tag does not verify; also the count of an AUTH answer (spec 3.7 check 6, 3.6). */
    AUTH,

    /** Refused message: answered NOT_OPEN. */
    REFUSED_NOT_OPEN,

    /** Refused message: answered UNKNOWN_ID. */
    REFUSED_UNKNOWN_ID,

    /** Refused message: answered UNSUPPORTED. */
    REFUSED_UNSUPPORTED,

    /** Refused message: answered NO_HANDLER. */
    REFUSED_NO_HANDLER,

    /** Refused message: answered MALFORMED. */
    REFUSED_MALFORMED,

    /** Refused message: answered TOO_LARGE. */
    REFUSED_TOO_LARGE,

    /** Refused message: answered BUSY. */
    REFUSED_BUSY,
}

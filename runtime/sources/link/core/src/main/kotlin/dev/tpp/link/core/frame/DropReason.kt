package dev.tpp.link.core.frame

/**
 * The 20 drop reasons of spec 3.6, in the order of that list. A dropped unit is counted under its reason.
 * The frame and packet layers produce the first fifteen of them; the others are decided by the session code.
 */
public enum class DropReason {
    /** Format bits of the control byte are not 0 (3.1). */
    BAD_FORMAT,

    /** Type bits 3 (3.1). */
    BAD_TYPE,

    /** A reserved flag bit is set (3.1, 3.3). */
    RESERVED_FLAG,

    /** The packet ends inside its fixed part or inside a packet varint (3.5 step 5). */
    TRUNCATED,

    /** A packet varint is not minimal, too long or out of range (3.5 step 5). */
    BAD_VARINT,

    /** A continuation fragment without payload, or a first fragment longer than total_len (3.2, 5.4). */
    BAD_FRAGMENT,

    /** A HELLO with a field out of range, or one that carries the own nonce (3.4, 8.2). */
    BAD_HELLO,

    /** The CRC trailer is missing or does not match (4.3). */
    CRC,

    /** A stream frame is not valid COBS (4.4). */
    COBS,

    /** A stream frame is longer than Fmax (4.4). */
    FRAME_TOO_LONG,

    /** A zero-length unit, an empty frame or the frame 01 (3.5 step 1). */
    EMPTY_FRAME,

    /** A packet is longer than the own max_packet (3.5 step 4). */
    OVERSIZE,

    /** DATA or ACK in state CLOSED or HELLO (3.5 step 6). */
    NOT_ESTABLISHED,

    /** A duplicate or old sequence number (5.2). */
    STALE_SEQ,

    /** A fragment at an offset above next_offset (6.2). */
    GAP,

    /** A best-effort continuation fragment with no matching slot (6.2). */
    NO_SLOT,

    /** DATA or ACK for a channel this side does not have (5.1). */
    NO_CHANNEL,

    /** An ACK that matches nothing in flight (6.3). */
    UNSOLICITED_ACK,

    /** A progress offset beyond what was sent, or at or above total_len (6.3). */
    BAD_ACK,

    /** ACKREQ missing or wrong, or a best-effort fragment on channel 0 (5.4 step 2). */
    PROTOCOL,

    /** A plain DATA or ACK packet that a required side does not process (3.7). Counted by a required side only. */
    PLAIN,

    /** A SEALED packet at a required side that is not keyed (3.7 check 3). */
    NO_KEYS,

    /** A SEALED packet whose counter fails the replay window (3.7 check 5). */
    REPLAY,

    /** A SEALED packet whose tag does not verify, or that the library could not open (3.7 check 6). */
    AUTH,
}

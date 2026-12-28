package dev.tpp.link.core.packet

private const val MIN_MAX_PACKET = 20
private const val MAX_NAMES = 12256
private const val MAX_CHANNEL = 15
private const val MAX_STATUS = 15
private const val MAX_SEQ = 255
private const val MAX_VERSION = 15
private const val MAX_OFFSET = 65534

/** A parsed or buildable packet of spec 3: HELLO, DATA or one of the two ACKs. */
public sealed interface Packet

/** The status of a final ACK (spec 3.3). 8 to 15 are reserved: never sent, a permanent failure when received. */
public object AckStatus {
    /** Delivered. */
    public const val OK: Int = 0

    /** No slot, no call entry, or the application refused it now. */
    public const val BUSY: Int = 1

    /** Payload above the receiver's limit. */
    public const val TOO_LARGE: Int = 2

    /** Id outside the agreed range or retired. */
    public const val UNKNOWN_ID: Int = 3

    /** Unknown kind or opcode, absent channel, second SETUP, unknown critical TLV. */
    public const val UNSUPPORTED: Int = 4

    /** Application channel before the receiver is receive-ready. */
    public const val NOT_OPEN: Int = 5

    /** Known id, nobody registered. */
    public const val NO_HANDLER: Int = 6

    /** Bad message header. */
    public const val MALFORMED: Int = 7

    /** The Noise read of a SECURE message failed (spec 10.3). The answer to a SECURE message only. */
    public const val AUTH: Int = 8
}

/**
 * A SEALED packet (spec 3.7, type 3) as it came off the wire, after the control byte was checked for reserved flags:
 * [bytes] is the whole outer packet (control, counter, ciphertext, tag). The core opens it; it is no other layer's
 * business. Only a link with a security configuration lets one through.
 */
public class SealedPacket(
    /** The outer packet, at least the control byte. */
    public val bytes: ByteArray,
) : Packet

/**
 * HELLO (spec 3.4), 18 bytes. Nonces are u32 values. [capabilities] is the raw byte (bit 0 RELIABLE); bits 3-1 of
 * the control byte are not kept: they are sent as 0 and ignored on receipt.
 */
public data class HelloPacket(
    /** Bit 0 of the control byte: "I have seen my own nonce echoed". */
    public val echo: Boolean,
    /** The highest link version (bits 7-4 of the versions byte). */
    public val highestVersion: Int,
    /** The lowest link version (bits 3-0 of the versions byte). */
    public val lowestVersion: Int,
    /** The sender's nonce, never 0. */
    public val myNonce: UInt,
    /** The peer nonce last seen, or 0. */
    public val echoNonce: UInt,
    /** The largest packet this side can receive, at least 20. */
    public val maxPacket: Int,
    /** The largest payload this side reassembles, at least 1. */
    public val maxMessage: Int,
    /** The fragments the peer may have outstanding, at least 1. */
    public val fragWindow: Int,
    /** The capabilities byte. */
    public val capabilities: Int,
    /** The number of entries in the name table, 0..12256. */
    public val namesCount: Int,
) : Packet {
    /** True when RELIABLE (bit 0 of the capabilities) is set. */
    public val reliable: Boolean get() = (capabilities and 1) != 0

    /** The stream_window W of the sender, 0..15 (bits 7-4 of the capabilities, spec 3.4); 0 means no streaming. */
    public val streamWindow: Int get() = capabilities ushr STREAM_WINDOW_SHIFT

    /** True when every field is in its range (spec 3.4); a HELLO that is not valid is BAD_HELLO and is never built. */
    public fun isValid(): Boolean =
        lowestVersion >= 1 && lowestVersion <= highestVersion && highestVersion <= MAX_VERSION &&
            myNonce != 0u && maxPacket in MIN_MAX_PACKET..U16_MAX && maxMessage in 1..U16_MAX &&
            fragWindow in 1..BYTE_MASK && capabilities in 0..BYTE_MASK && namesCount in 0..MAX_NAMES

    private companion object {
        const val U16_MAX = 65535
        const val STREAM_WINDOW_SHIFT = 4
    }
}

/** An ACK (spec 3.3): it acknowledges a message that this side sent, on [channel], with the ACKREQ sequence [seq]. */
public sealed interface AckPacket : Packet {
    /** The channel, 0..15. */
    public val channel: Int

    /** The sequence number of the acknowledged message, 0..255. */
    public val seq: Int
}

/** A final ACK: control 20, then channel and [status], then seq. */
public data class FinalAck(
    override val channel: Int,
    /** The final status, 0..15 (see [AckStatus]). */
    public val status: Int,
    override val seq: Int,
) : AckPacket {
    init {
        require(channel in 0..MAX_CHANNEL && status in 0..MAX_STATUS && seq in 0..MAX_SEQ) { "field out of range" }
    }
}

/** A progress ACK: control 21, channel with status 0, seq, then [offset] 1..65534 payload bytes received in order. */
public data class ProgressAck(
    override val channel: Int,
    override val seq: Int,
    /** The payload bytes received in order so far. */
    public val offset: Int,
) : AckPacket {
    init {
        require(channel in 0..MAX_CHANNEL && seq in 0..MAX_SEQ && offset in 1..MAX_OFFSET) { "field out of range" }
    }
}

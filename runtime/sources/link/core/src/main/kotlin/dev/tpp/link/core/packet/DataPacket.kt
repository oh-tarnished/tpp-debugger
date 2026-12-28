package dev.tpp.link.core.packet

private const val MAX_CHANNEL = 15
private const val MAX_KIND = 15
private const val MAX_SEQ = 255
private const val MAX_OFFSET = 65534
private const val MAX_TOTAL_LEN = 65535

/**
 * The fragment fields of a DATA packet with FRAG (spec 3.2): the [offset] of this fragment's data in the payload,
 * 0..65534, and, for the first fragment only (offset 0), the payload length [totalLen] of the whole message,
 * 1..65535. For a continuation fragment [totalLen] is 0 (it is not on the wire).
 */
public data class Fragment(
    /** The offset of this fragment's data in the payload. */
    public val offset: Int,
    /** The payload length of the whole message; 0 when [offset] is not 0. */
    public val totalLen: Int = 0,
) {
    init {
        require(
            offset in 0..MAX_OFFSET && (if (offset == 0) totalLen in 1..MAX_TOTAL_LEN else totalLen == 0),
        ) { "fragment fields out of range" }
    }
}

/**
 * A DATA packet (spec 3.2). [body] is everything after the fixed part and the fragment fields: for a whole message
 * or a first fragment the message header of its kind (none on channel 0) and then the payload, for a continuation
 * fragment the payload. The header is read by [readHeader], because an error in it is a message-level error
 * (MALFORMED, spec 5.4) and not a drop of the packet. The array is taken over, not copied: do not change it.
 * [kind] is the kind nibble (the opcode on channel 0).
 */
public class DataPacket(
    /** The channel, 0..15. */
    public val channel: Int,
    /** The kind nibble, 0..15. */
    public val kind: Int,
    /** True when ACKREQ is set: [seq] is in the acknowledged space. */
    public val ackReq: Boolean,
    /** The sequence number, 0..255. */
    public val seq: Int,
    /** The fragment fields, or null for a whole message. */
    public val fragment: Fragment?,
    /** The header and payload, or the payload of a continuation fragment. */
    public val body: ByteArray,
) : Packet {
    init {
        require(channel in 0..MAX_CHANNEL && kind in 0..MAX_KIND && seq in 0..MAX_SEQ) { "field out of range" }
    }

    /** True for a whole message or a first fragment: the packet that carries the message header. */
    public val isFirst: Boolean get() = fragment == null || fragment.offset == 0

    /**
     * Reads the message header of the body (spec 5.4 steps 4 and 5): [HeaderResult.UnsupportedKind] for an unknown kind
     * on channels 1..15 (the kinds 4 to 8 are known only when [streaming] is true), [HeaderResult.Malformed] for a
     * header error, a payload after a header that has none (CANCEL, END, GRANT, RGRANT), or a first fragment
     * with no payload byte after its header (also on channel 0, where the header is empty), [HeaderResult.NoHeader]
     * on channel 0 and in a continuation fragment. The opcode of channel 0 is for the caller to check.
     */
    public fun readHeader(streaming: Boolean = false): HeaderResult {
        val raw =
            if (isFirst && channel != 0) {
                MessageHeaders.read(kind, body, 0, body.size, streaming)
            } else {
                HeaderResult.NoHeader
            }
        val headerLength = if (raw is HeaderResult.Found) raw.length else 0
        val payloadLength = body.size - headerLength
        // Q3: a CANCEL with a payload, or any first fragment of a CANCEL, is MALFORMED; END, GRANT and RGRANT likewise
        val malformed =
            when {
                raw is HeaderResult.UnsupportedKind -> false
                raw is HeaderResult.Found && raw.header.hasNoPayload() -> payloadLength > 0 || fragment != null
                else -> fragment != null && isFirst && payloadLength == 0
            }
        return if (malformed) HeaderResult.Malformed else raw
    }

    /**
     * True for a FRAG at offset 0 whose message header can be read and whose payload is all of total_len (spec 5.4
     * after step 6, spec 6.2 first row): it is a whole message in one packet.
     */
    public fun completeInItself(streaming: Boolean = false): Boolean {
        val first = fragment
        val header = if (first != null && first.offset == 0) readHeader(streaming) else null
        val length =
            when (header) {
                is HeaderResult.Found -> header.length
                is HeaderResult.NoHeader -> 0
                else -> null
            }
        return first != null && length != null && body.size - length == first.totalLen
    }

    /** A copy of the payload when the header has [headerLength] bytes (0 for [HeaderResult.NoHeader]). */
    public fun payload(headerLength: Int): ByteArray = body.copyOfRange(headerLength, body.size)

    override fun equals(other: Any?): Boolean =
        other is DataPacket &&
            channel == other.channel && kind == other.kind && ackReq == other.ackReq && seq == other.seq &&
            fragment == other.fragment && body.contentEquals(other.body)

    override fun hashCode(): Int = ((channel * HASH + kind) * HASH + seq) * HASH + body.contentHashCode()

    override fun toString(): String = "DataPacket($channel/$kind/$seq ack=$ackReq $fragment ${body.size}B)"

    private companion object {
        const val HASH = 31
    }
}

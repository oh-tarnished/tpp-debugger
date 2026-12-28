package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.packet.MessageHeader

/** The outcome of an acknowledged message that was lost with its session (the others are the final status 0..15). */
internal const val OUTCOME_LOST = -1

/** Who gets the news about a message: the layer that made it (publish, ping, SETUP, REQUEST, REPLY, CANCEL). */
internal interface TxOwner {
    /** The first packet of a send is about to be made (also of a resend after BUSY); a REQUEST sets its deadline. */
    fun beforeFirstPacket(
        message: TxMessage,
        nowMs: Long,
    ) = Unit

    /** A final ACK BUSY came: false when the message is not sent again (a REQUEST that is cancelled or replied). */
    fun resendOnBusy(message: TxMessage): Boolean = true

    /** An acknowledged message ended: [outcome] is the final status 0..15 or [OUTCOME_LOST]. */
    fun finished(
        message: TxMessage,
        outcome: Int,
    )
}

/**
 * A message to send: [kind] is the kind nibble (the opcode on channel 0), [header] the message header (none on channel
 * 0; the owner may replace it in [TxOwner.beforeFirstPacket]), [payload] the payload. [owner] is told of the end of
 * an acknowledged message; a best-effort message has none.
 */
internal class TxMessage(
    val channel: Int,
    val kind: Int,
    val acknowledged: Boolean,
    var header: MessageHeader?,
    val payload: ByteArray,
    val owner: TxOwner?,
) {
    /** False for a CANCEL: it is kept in its call entry and takes no transmit slot (spec 7.4). */
    var needsSlot = true
}

/** Where an acknowledged message is (spec 14.2): SENDING, WAITING for the final ACK, or waiting to resend. */
internal enum class Phase { SENDING, WAITING, BUSY_WAIT }

/** The sender variables of the acknowledged message in flight on a channel (spec 6.1). */
internal class Flight(
    val message: TxMessage,
) {
    var seq = 0
    var phase = Phase.SENDING
    var ackedOffset = 0
    var nextOffset = 0

    /** The highest end offset taken in this send; -1 until a packet was taken. */
    var sentEnd = -1
    var retries = 0
    var timeout = 0L

    /** The sends so far: the first one and the resends after BUSY (at most 9, spec 6.6). */
    var sends = 1

    /** The packet size kept for this send (spec 4.2); 0 until its first packet is made. */
    var packetSize = 0
    var fragmented = false

    /** True after a retransmission timer expired, until the packets that were taken before are taken again. */
    var repeating = false
    val outstanding = ArrayDeque<Int>()

    /** Starts a send with [newSeq] and the first timeout [first]: the first one, or a resend after BUSY. */
    fun restart(
        newSeq: Int,
        first: Long,
    ) {
        seq = newSeq
        phase = Phase.SENDING
        ackedOffset = 0
        nextOffset = 0
        sentEnd = -1
        retries = 0
        timeout = first
        packetSize = 0
        fragmented = false
        repeating = false
        outstanding.clear()
    }
}

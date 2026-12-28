package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.engine.TimerKind
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.MessageHeader

/** What a fragment did to a slot (spec 6.2): copied, copied and the message is complete, or one of the drops. */
internal enum class SlotResult { COPIED, COMPLETE, BAD_FRAGMENT, DUPLICATE, GAP }

/**
 * A reassembly slot (spec 6.2): keyed by (channel, ACKREQ), it holds the seq, the parsed message header, total_len,
 * next_offset, the progress count and the reassembly timer. The buffer grows with the bytes received (never beyond
 * total_len, which admission has checked against max_message): a first fragment does not allocate total_len bytes.
 */
internal class RxSlot(
    private val reassemblyMs: Long,
    onTimeout: (RxSlot) -> Unit,
) {
    var used = false
        private set
    var channel = 0
        private set
    var ackReq = false
        private set
    var seq = 0
        private set
    var kind = 0
        private set
    var header: MessageHeader? = null
        private set
    var totalLen = 0
        private set
    var nextOffset = 0
        private set

    /** The fragments accepted since the last progress ACK was marked (it starts at 1 with the first fragment). */
    var count = 0

    /** The payload received so far, at least [nextOffset] bytes; when the message is complete: exactly [totalLen]. */
    var buffer = NONE
        private set

    /** The reassembly timer; the owner of the slots adds it to the timers. */
    val timer = OneShotTimer(TimerKind.REASSEMBLY) { onTimeout(this) }

    /** True when the slot is in use for this key and this seq (spec 6.2: all three must be equal). */
    fun matches(
        channel: Int,
        ackReq: Boolean,
        seq: Int,
    ): Boolean = used && this.channel == channel && this.ackReq == ackReq && this.seq == seq

    /** True when the slot is in use for this key, whatever its seq. */
    fun holds(
        channel: Int,
        ackReq: Boolean,
    ): Boolean = used && this.channel == channel && this.ackReq == ackReq

    /** Takes the slot for a message; the first [first] payload bytes are copied, the timer starts at [nowMs]. */
    fun open(
        packet: DataPacket,
        message: Accepted,
        first: ByteArray,
        nowMs: Long,
    ) {
        used = true
        channel = packet.channel
        ackReq = packet.ackReq
        seq = packet.seq
        kind = message.kind
        header = message.header
        totalLen = message.totalLen
        buffer = first // a copy that the caller made for this slot
        nextOffset = first.size
        count = 1
        timer.start(nowMs, reassemblyMs)
    }

    /** Frees the slot; its timer stops. */
    fun free() {
        used = false
        header = null
        buffer = NONE
        timer.stop()
    }

    /** A fragment at [offset] with [data] arrived (spec 6.2 table); the timer restarts for all but a bad fragment. */
    fun feed(
        offset: Int,
        data: ByteArray,
        nowMs: Long,
    ): SlotResult {
        val result =
            when {
                offset < nextOffset -> SlotResult.DUPLICATE
                offset > nextOffset -> SlotResult.GAP
                offset + data.size > totalLen -> SlotResult.BAD_FRAGMENT
                else -> copy(data)
            }
        if (result != SlotResult.BAD_FRAGMENT) timer.start(nowMs, reassemblyMs) // Q33
        return result
    }

    private fun copy(data: ByteArray): SlotResult {
        val end = nextOffset + data.size
        if (end > buffer.size) buffer = buffer.copyOf(minOf(totalLen, maxOf(end, buffer.size * 2)))
        data.copyInto(buffer, nextOffset)
        nextOffset = end
        count++
        return if (nextOffset == totalLen) SlotResult.COMPLETE else SlotResult.COPIED
    }

    private companion object {
        val NONE = ByteArray(0)
    }
}

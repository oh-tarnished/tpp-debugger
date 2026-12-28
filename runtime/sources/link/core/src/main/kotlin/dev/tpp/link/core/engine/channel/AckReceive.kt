package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.frame.DropReason
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.Fragment
import dev.tpp.link.core.packet.RequestHeader

private const val SEQ_MASK = 255

/**
 * The receiver of acknowledged messages (spec 5.2 table of d, 5.4, 6.2): the current message (d = 0) is judged and
 * answered, a copy of the message just finished (d = 255) repeats its final ACK, anything else is stale.
 */
internal class AckReceive(
    private val env: ChannelEnv,
    private val out: AckOut,
    private val parts: ReceiveParts,
) {
    /** An acknowledged DATA packet of a channel this side has, after the ACKREQ rules. */
    fun receive(
        packet: DataPacket,
        nowMs: Long,
    ) {
        val rx = out.states[packet.channel]
        when ((packet.seq - rx.expected) and SEQ_MASK) {
            0 -> {
                current(packet, rx, nowMs)
            }

            SEQ_MASK -> {
                env.counters.drop(DropReason.STALE_SEQ)
                if (rx.finished) rx.markFinal()
            }

            else -> {
                env.counters.drop(DropReason.STALE_SEQ)
            }
        }
    }

    private fun current(
        packet: DataPacket,
        rx: RxState,
        nowMs: Long,
    ) {
        val fragment = packet.fragment
        val slot = parts.slots.match(packet.channel, true, packet.seq)
        when {
            fragment == null -> first(packet, rx, nowMs)
            slot == null && fragment.offset > 0 -> noSlot(packet, rx)
            slot == null -> first(packet, rx, nowMs)
            fragment.offset > 0 -> inSlot(packet, fragment, slot, rx, nowMs)
            else -> overSlot(packet, fragment, slot, rx, nowMs)
        }
    }

    /**
     * A first fragment with the seq of an open slot (spec 5.4, after the continuation paragraph): steps 1 to 6 run as
     * for any first fragment, the answer of a refusal ends the message and frees the slot; after step 6 it is complete
     * in itself (steps 7 to 9 run: spec 6.2 row 1) or a repeat of the first fragment (STALE_SEQ).
     */
    private fun overSlot(
        packet: DataPacket,
        fragment: Fragment,
        slot: RxSlot,
        rx: RxState,
        nowMs: Long,
    ) {
        when (val early = parts.admit.early(packet)) {
            is Admission.BadFragment -> {
                env.counters.drop(DropReason.BAD_FRAGMENT)
            }

            is Admission.Refused -> {
                parts.slots.dropKey(packet.channel, true)
                answer(Arrived(packet.channel, true, packet.kind, null), early.status, rx)
            }

            else -> {
                val whole = packet.completeInItself(env.streaming)
                if (whole) first(packet, rx, nowMs) else inSlot(packet, fragment, slot, rx, nowMs)
            }
        }
    }

    /** A continuation fragment that no slot holds: the message is answered BUSY (spec 6.2, Q28). */
    private fun noSlot(
        packet: DataPacket,
        rx: RxState,
    ) = answer(Arrived(packet.channel, true, NO_KIND, null), AckStatus.BUSY, rx)

    private fun first(
        packet: DataPacket,
        rx: RxState,
        nowMs: Long,
    ) {
        when (val admission = parts.admit.judge(packet)) {
            is Admission.BadFragment -> env.counters.drop(DropReason.BAD_FRAGMENT)
            is Admission.Refused -> refused(packet, admission.status, rx)
            is Admission.Accepted -> admitted(packet, admission, rx, nowMs)
        }
    }

    /** A whole message that arrives frees the slot of its key also when it is refused (spec 6.2, Q140). */
    private fun refused(
        packet: DataPacket,
        status: Int,
        rx: RxState,
    ) {
        if (packet.fragment == null || packet.completeInItself(env.streaming)) {
            parts.slots.dropKey(packet.channel, true)
        }
        answer(Arrived(packet.channel, true, packet.kind, null), status, rx)
    }

    private fun admitted(
        packet: DataPacket,
        accepted: Accepted,
        rx: RxState,
        nowMs: Long,
    ) {
        val message = Arrived(packet, accepted)
        val payload = packet.payload(accepted.headerLength)
        parts.slots.dropKey(packet.channel, true)
        val slot = if (payload.size == accepted.totalLen) null else parts.slots.take(packet.channel)
        when {
            payload.size == accepted.totalLen -> {
                deliver(message, payload, rx, nowMs)
            }

            slot == null -> {
                answer(message, AckStatus.BUSY, rx, release = true)
            }

            else -> {
                slot.open(packet, accepted, payload, nowMs)
                env.markProgress(rx, slot, always = false)
            }
        }
    }

    private fun inSlot(
        packet: DataPacket,
        fragment: Fragment,
        slot: RxSlot,
        rx: RxState,
        nowMs: Long,
    ) {
        when (slot.feed(fragment.offset, packet.body, nowMs)) {
            SlotResult.COMPLETE -> {
                val message = Arrived(slot)
                val payload = slot.buffer
                slot.free()
                deliver(message, payload, rx, nowMs)
            }

            SlotResult.COPIED -> {
                env.markProgress(rx, slot, always = false)
            }

            SlotResult.BAD_FRAGMENT -> {
                env.counters.drop(DropReason.BAD_FRAGMENT)
            }

            SlotResult.DUPLICATE -> {
                env.counters.drop(DropReason.STALE_SEQ)
                env.markProgress(rx, slot, always = true)
            }

            SlotResult.GAP -> {
                env.counters.drop(DropReason.GAP)
                env.markProgress(rx, slot, always = true)
            }
        }
    }

    private fun deliver(
        message: Arrived,
        payload: ByteArray,
        rx: RxState,
        nowMs: Long,
    ) {
        val status = parts.completion.deliver(message, payload, nowMs)
        answer(message, status, rx, release = status != AckStatus.OK)
    }

    /** The message is finished with [status]: counted, answered, its seq consumed; [release] frees a reserved entry. */
    private fun answer(
        message: Arrived,
        status: Int,
        rx: RxState,
        release: Boolean = false,
    ) {
        val header = message.header
        if (release && header is RequestHeader) parts.calls.abandoned(header)
        parts.completion.answered(message, status)
        rx.finish(status)
    }
}

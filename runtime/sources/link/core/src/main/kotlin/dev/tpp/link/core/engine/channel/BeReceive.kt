package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.frame.DropReason
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.Fragment

private const val SEQ_MASK = 255

/** The best-effort stale window of spec 5.2: the same seq or one of the 15 before it. */
private const val STALE_WINDOW = 16

/**
 * The receiver of best-effort messages (spec 5.2, 5.4, 6.2): a stale seq is dropped, an accepted one is remembered
 * whatever happens to the message, and nothing is ever answered. A refused message is counted.
 */
internal class BeReceive(
    private val env: ChannelEnv,
    private val out: AckOut,
    private val parts: ReceiveParts,
) {
    /** A best-effort DATA packet of a channel this side has, after the ACKREQ rules. */
    fun receive(
        packet: DataPacket,
        nowMs: Long,
    ) {
        val rx = out.states[packet.channel]
        val fragment = packet.fragment
        when {
            fragment != null && fragment.offset > 0 -> continuation(packet, fragment, nowMs)
            stale(rx, packet.seq) -> env.counters.drop(DropReason.STALE_SEQ)
            else -> first(packet, rx, nowMs)
        }
    }

    private fun stale(
        rx: RxState,
        seq: Int,
    ): Boolean = rx.haveBe && ((rx.lastBe - seq) and SEQ_MASK) < STALE_WINDOW

    private fun first(
        packet: DataPacket,
        rx: RxState,
        nowMs: Long,
    ) {
        when (val admission = parts.admit.judge(packet)) {
            is Admission.BadFragment -> {
                env.counters.drop(DropReason.BAD_FRAGMENT)
            }

            is Admission.Refused -> {
                accept(packet, rx)
                parts.completion.answered(Arrived(packet.channel, false, packet.kind, null), admission.status)
            }

            is Admission.Accepted -> {
                accept(packet, rx)
                admitted(packet, admission, nowMs)
            }
        }
    }

    /** The seq is accepted: remembered, and the slot that the channel holds for another seq is freed. */
    private fun accept(
        packet: DataPacket,
        rx: RxState,
    ) {
        rx.lastBe = packet.seq
        rx.haveBe = true
        parts.slots.dropKey(packet.channel, false)
    }

    private fun admitted(
        packet: DataPacket,
        accepted: Accepted,
        nowMs: Long,
    ) {
        val message = Arrived(packet, accepted)
        val payload = packet.payload(accepted.headerLength)
        val whole = payload.size == accepted.totalLen
        val slot = if (whole) null else parts.slots.take(packet.channel)
        when {
            whole -> parts.completion.answered(message, parts.completion.deliver(message, payload, nowMs))
            slot == null -> parts.completion.answered(message, AckStatus.BUSY)
            else -> slot.open(packet, accepted, payload, nowMs)
        }
    }

    private fun continuation(
        packet: DataPacket,
        fragment: Fragment,
        nowMs: Long,
    ) {
        val slot = parts.slots.match(packet.channel, false, packet.seq)
        if (slot == null) {
            env.counters.drop(DropReason.NO_SLOT)
        } else {
            val result = slot.feed(fragment.offset, packet.body, nowMs)
            if (result == SlotResult.COMPLETE) {
                val message = Arrived(slot)
                val payload = slot.buffer
                slot.free()
                parts.completion.answered(message, parts.completion.deliver(message, payload, nowMs))
            } else {
                dropped(result)?.let { env.counters.drop(it) }
                if (result == SlotResult.GAP) parts.slots.abandon(slot)
            }
        }
    }

    /** The drop reason of a fragment that was not copied, or null when it was (spec 6.2). */
    private fun dropped(result: SlotResult): DropReason? =
        when (result) {
            SlotResult.BAD_FRAGMENT -> DropReason.BAD_FRAGMENT
            SlotResult.DUPLICATE -> DropReason.STALE_SEQ
            SlotResult.GAP -> DropReason.GAP
            else -> null
        }
}

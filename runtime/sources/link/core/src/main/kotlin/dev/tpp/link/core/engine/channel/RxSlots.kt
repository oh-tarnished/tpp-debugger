package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.packet.RequestHeader

/**
 * The reassembly slots (spec 6.2): one pool for channels 1..15 and one slot of its own for channel 0, outside the
 * pool. A slot freed without its message being delivered (timeout, a newer message, the session) tells the calls layer
 * when it held an admitted REQUEST.
 */
internal class RxSlots(
    private val env: ChannelEnv,
    private val calls: CallLayer,
) {
    private val pool = List(env.limits.rxSlots) { newSlot() }
    private val control = newSlot()

    /** The slot of (channel, ACKREQ, seq), or null: a slot with another seq counts as no slot. */
    fun match(
        channel: Int,
        ackReq: Boolean,
        seq: Int,
    ): RxSlot? = all().firstOrNull { it.matches(channel, ackReq, seq) }

    /** Frees the slot that holds (channel, ACKREQ), whatever its seq: the sender has moved on. */
    fun dropKey(
        channel: Int,
        ackReq: Boolean,
    ) {
        all().filter { it.holds(channel, ackReq) }.forEach { abandon(it) }
    }

    /** A free slot for [channel]: the pool's, or channel 0's own; null when none is free. */
    fun take(channel: Int): RxSlot? = (if (channel == 0) listOf(control) else pool).firstOrNull { !it.used }

    /** True when the slot of channel 0 holds a message of [kind] (a SECURE message: spec 3.7, progress ACKs). */
    fun controlHolds(kind: Int): Boolean = control.used && control.kind == kind

    /** Frees every slot (the session ended). */
    fun clear() {
        all().filter { it.used }.forEach { abandon(it) }
    }

    /** Frees [slot] without delivery: an admitted REQUEST in it is told to the calls layer. */
    fun abandon(slot: RxSlot) {
        val header = slot.header
        slot.free()
        if (header is RequestHeader) calls.abandoned(header)
    }

    private fun all(): List<RxSlot> = pool + control

    private fun newSlot(): RxSlot {
        val slot = RxSlot(env.limits.reassemblyMs) { abandon(it) }
        env.services.timers.add(slot.timer)
        return slot
    }
}

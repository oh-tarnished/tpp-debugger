package dev.tpp.link.core.engine.channel

/**
 * Marks a progress ACK for [slot] on [rx] (spec 5.3) when progress ACKs are in use and [always] is set or the slot has
 * taken half a window of fragments since the last one; the count of the slot starts again.
 */
internal fun ChannelEnv.markProgress(
    rx: RxState,
    slot: RxSlot,
    always: Boolean,
) {
    val threshold = (limits.fragWindow + 1) / 2
    if (progressInUse() && (always || slot.count >= threshold)) {
        rx.markProgress(slot.seq, slot.nextOffset)
        slot.count = 0
    }
}

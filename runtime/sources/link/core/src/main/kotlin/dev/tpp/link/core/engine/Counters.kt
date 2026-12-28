package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.frame.DropReason

private const val U32_MASK = 0xFFFFFFFFL

/** [value] + 1 as a u32: it wraps from 2^32 - 1 to 0. */
internal fun nextU32(value: Long): Long = (value + 1) and U32_MASK

/** The 35 local counters of spec 3.6: u32 values that wrap and are never reset. */
internal class Counters {
    private val values = LongArray(LinkCounter.entries.size)

    /** Counts one more of [counter]. */
    fun add(counter: LinkCounter) {
        values[counter.ordinal] = nextU32(values[counter.ordinal])
    }

    /** Counts one drop under [reason] (the counters of the drop reasons are in the order of [DropReason]). */
    fun drop(reason: DropReason) {
        add(LinkCounter.entries[FIRST_DROP + reason.ordinal])
    }

    /** The value of [counter], 0 to 2^32 - 1. */
    fun get(counter: LinkCounter): Long = values[counter.ordinal]

    private companion object {
        val FIRST_DROP: Int = LinkCounter.BAD_FORMAT.ordinal
    }
}

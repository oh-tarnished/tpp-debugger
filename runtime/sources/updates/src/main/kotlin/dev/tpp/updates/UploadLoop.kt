package dev.tpp.updates

internal const val NO_OFFSET = -1L

private const val STALLED_SEGMENTS = 3

/** How one UploadImage call ended, for the loop. */
internal enum class Segment {
    /** The call ended with an answer or a fault that the status read explains; it counts toward a stall. */
    COUNTED,

    /** The device asked for a pause (UNAVAILABLE, BUSY, BATTERY_LOW, a lost session): the count starts again. */
    PAUSED,

    /**
     * The session said that it has no streaming; it is believed when it says so five times in a row, for one answer
     * may come from a session that was just cut.
     */
    UNSUPPORTED,
}

/** What the loop remembers between two reads of the status. */
internal class Loop {
    var last = NO_OFFSET
    var stalls = 0
    var segments = 0
    var pauses = 0
    var unsupported = 0

    /** True when the third segment in a row gained no byte. */
    fun stalled(offset: Long): Boolean {
        stalls = if (offset <= last) stalls + 1 else 0
        last = offset
        return stalls >= STALLED_SEGMENTS
    }
}

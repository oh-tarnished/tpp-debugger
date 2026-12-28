package dev.tpp.debugger.engine.log

private const val KEEP = 5
private const val LEAST_GAPS = 2
private const val FACTOR = 3
private const val LEAST_MS = 3000L

/**
 * Notices when messages that came regularly stop. It learns the time between them, so it needs three messages before it
 * can say anything, and it says silence after three times the longest gap it knows, at least three seconds.
 */
class SilenceWatch {
    private val gaps = ArrayDeque<Long>()
    private var last: Long? = null

    /** A message arrived at [now]. Returns how long it was silent before it, or null when it was not. */
    fun arrived(now: Long): Long? {
        val silent = silentFor(now)
        last?.let { gaps.addLast(now - it) }
        if (silent != null) gaps.removeLast()
        if (gaps.size > KEEP) gaps.removeFirst()
        last = now
        return silent
    }

    /** How long it has been silent at [now], or null when it is not silent, or nothing is known yet. */
    fun silentFor(now: Long): Long? {
        val since = last ?: return null
        if (gaps.size < LEAST_GAPS) return null
        val quiet = now - since
        return quiet.takeIf { it > maxOf(LEAST_MS, gaps.max() * FACTOR) }
    }

    /** Forgets everything: the session ended, or the time between messages was changed. */
    fun reset() {
        gaps.clear()
        last = null
    }
}

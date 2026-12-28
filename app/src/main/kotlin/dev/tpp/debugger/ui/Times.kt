package dev.tpp.debugger.ui

private const val SECOND = 1000L
private const val MINUTE = 60L
private const val HOUR = 3600L

/** A moment of a session, counted from its start: 1:07, or 1:02:03. */
fun clockOf(ms: Long): String {
    val seconds = ms / SECOND
    val short = "%d:%02d".format(seconds / MINUTE % MINUTE, seconds % MINUTE)
    return if (seconds < HOUR) short else "%d:%02d:%02d".format(seconds / HOUR, seconds / MINUTE % MINUTE, seconds % MINUTE)
}

/** A length of time in words: 46 s, 3 min, 2 h 5 min. */
fun spanOf(ms: Long): String {
    val seconds = maxOf(0, ms) / SECOND
    val minutes = seconds / MINUTE
    return when {
        seconds < MINUTE -> "$seconds s"
        seconds < HOUR -> "$minutes min"
        else -> "${seconds / HOUR} h ${minutes % MINUTE} min"
    }
}

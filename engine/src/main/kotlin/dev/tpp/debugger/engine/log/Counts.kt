package dev.tpp.debugger.engine.log

/**
 * What was counted since the session was started, all of it on the wire.
 *
 * @property received the messages that arrived
 * @property sent the messages that left
 * @property again the packets that either side sent once more
 * @property dropped the units that were unreadable or lost on purpose
 * @property refused the messages and calls that the other side refused
 * @property sessions how many times a session opened
 */
data class Counts(
    val received: Int = 0,
    val sent: Int = 0,
    val again: Int = 0,
    val dropped: Int = 0,
    val refused: Int = 0,
    val sessions: Int = 0,
) {
    /** How often the session opened again. */
    val reconnects: Int get() = maxOf(0, sessions - 1)
}

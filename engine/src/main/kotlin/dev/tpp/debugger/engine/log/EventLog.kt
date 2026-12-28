package dev.tpp.debugger.engine.log

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val DEFAULT_CAPACITY = 2000

/** The last [capacity] events, oldest first; older ones are forgotten and counted. Safe to use from any thread. */
class EventLog(
    private val capacity: Int = DEFAULT_CAPACITY,
) {
    private val events = ArrayDeque<LogEvent>()
    private val versionNow = MutableStateFlow(0L)
    private var nextId = 1L

    /** Changes with every change of the log: collect it, then take a [snapshot]. */
    val version: StateFlow<Long> = versionNow

    /** How many events were forgotten to make room. */
    var forgotten: Long = 0
        private set

    /** Adds the event that [make] builds with its number, and returns the number. */
    fun add(make: (Long) -> LogEvent): Long =
        synchronized(events) {
            val id = nextId++
            events.addLast(make(id))
            if (events.size > capacity) {
                events.removeFirst()
                forgotten++
            }
            versionNow.value++
            id
        }

    /** Replaces the event [id] by what [change] makes of it; does nothing when it is forgotten. */
    fun change(
        id: Long,
        change: (LogEvent) -> LogEvent,
    ) {
        synchronized(events) {
            val first = events.firstOrNull()?.id ?: return
            val at = (id - first).toInt()
            if (at !in events.indices) return
            events[at] = change(events[at])
            versionNow.value++
        }
    }

    /** The events now, oldest first. */
    fun snapshot(): List<LogEvent> = synchronized(events) { events.toList() }

    /** The event [id], or null when it is forgotten. */
    fun find(id: Long): LogEvent? = synchronized(events) { events.firstOrNull { it.id == id } }
}

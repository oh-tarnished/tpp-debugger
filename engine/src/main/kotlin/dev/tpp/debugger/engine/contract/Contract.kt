package dev.tpp.debugger.engine.contract

import dev.tpp.link.core.LinkConfig

/** What an entry of a contract is. */
enum class EntryKind {
    /** A message that one side publishes; nobody answers it. */
    TOPIC,

    /** A request with one answer. */
    CALL,

    /** A request with many answers. */
    SERVER_STREAM,

    /** A shape that this app cannot send yet (a stream of requests). */
    OTHER_STREAM,
}

/**
 * One topic, call or stream of a contract.
 *
 * @property id the number on the wire
 * @property channel the channel on the wire
 * @property name the short name, for example ConfigureReporting
 * @property kind what it is
 * @property doc one plain sentence about it
 * @property request the message that is published or asked
 * @property reply the message that answers; it has no fields for a topic
 * @property deadlineMs how long a call may take
 * @property repeatable whether sending it twice changes nothing more than sending it once
 * @property fromDevice whether the device starts it
 */
class Entry(
    val id: Int,
    val channel: Int,
    val name: String,
    val kind: EntryKind,
    val doc: String,
    val request: Shape,
    val reply: Shape,
    val deadlineMs: Int,
    val repeatable: Boolean,
    val fromDevice: Boolean,
)

/**
 * Everything that the app knows about a service before it connects.
 *
 * @property id a stable name, used to remember the choice
 * @property title the name that a person reads, for example Thermometer
 * @property source where the description comes from, for example thermo.proto
 * @property about one sentence about the service
 * @property entries its topics, calls and streams
 * @property config the settings of a link that speaks it
 * @property own whether a person added it to the app
 * @property byTool the numbers of the entries that only a tool of the app uses, so that nobody calls them by accident
 */
class Contract(
    val id: String,
    val title: String,
    val source: String,
    val about: String,
    val entries: List<Entry>,
    val config: LinkConfig,
    val own: Boolean = false,
    val byTool: Set<Int> = emptySet(),
) {
    /** What the device publishes. */
    val topics: List<Entry> = entries.filter { it.kind == EntryKind.TOPIC && it.fromDevice }

    /** What the app can call. */
    val calls: List<Entry> = entries.filter { !it.fromDevice && it.kind in CALLABLE && it.id !in byTool }

    /** The entry with the number [id], or null. */
    fun entry(id: Int): Entry? = entries.firstOrNull { it.id == id }

    private companion object {
        val CALLABLE = setOf(EntryKind.CALL, EntryKind.SERVER_STREAM)
    }
}

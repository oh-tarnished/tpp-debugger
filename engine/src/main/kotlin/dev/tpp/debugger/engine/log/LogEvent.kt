package dev.tpp.debugger.engine.log

import dev.tpp.debugger.engine.contract.Decoded
import dev.tpp.debugger.engine.wire.Way

/** What an event is about: the filters of the traffic list. */
enum class EventKind {
    /** The session itself. */
    SESSION,

    /** A published message. */
    MESSAGE,

    /** A call, one of its answers, or its end. */
    CALL,

    /** Something that went wrong with no message to show. */
    PROBLEM,
}

/** How an event should look. */
enum class Tone {
    /** Nothing special. */
    PLAIN,

    /** A call that was answered. */
    GOOD,

    /** Something a person should look at. */
    BAD,
}

/** One plain fact about how a message travelled. */
data class Fact(
    /** What it is about. */
    val name: String,
    /** The value. */
    val value: String,
)

/**
 * One thing that happened.
 *
 * @property id its number in the log, rising
 * @property atMs when, in milliseconds since the session was started
 * @property way which way it travelled, or null when nothing travelled
 * @property kind what it is about
 * @property name the name in the contract, or a short word
 * @property says it in a few words
 * @property tone how it should look
 * @property payload the bytes of the message, or null when there is none
 * @property decoded the payload, read with the contract
 * @property facts how it travelled
 * @property entry the number of the entry of the contract, or null
 * @property onPurpose whether a test or a tool of the app caused it, so that it is no problem of the device
 */
class LogEvent(
    val id: Long,
    val atMs: Long,
    val way: Way?,
    val kind: EventKind,
    val name: String,
    val says: String,
    val tone: Tone = Tone.PLAIN,
    val payload: ByteArray? = null,
    val decoded: Decoded? = null,
    val facts: List<Fact> = emptyList(),
    val entry: Int? = null,
    val onPurpose: Boolean = false,
) {
    /** The same event, told differently. */
    fun retold(
        says: String = this.says,
        tone: Tone = this.tone,
        facts: List<Fact> = this.facts,
    ): LogEvent = LogEvent(id, atMs, way, kind, name, says, tone, payload, decoded, facts, entry, onPurpose)

    /** Whether [text] is in its name, its words or its fields. */
    fun matches(text: String): Boolean {
        val wanted = text.trim()
        return wanted.isEmpty() ||
            name.contains(wanted, ignoreCase = true) ||
            says.contains(wanted, ignoreCase = true) ||
            decoded?.fields.orEmpty().any { it.name.contains(wanted, true) || it.value.contains(wanted, true) }
    }
}

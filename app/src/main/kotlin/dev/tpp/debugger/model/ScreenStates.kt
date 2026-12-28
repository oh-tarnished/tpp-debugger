package dev.tpp.debugger.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.Entry
import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.log.LogEvent
import dev.tpp.debugger.engine.log.Tone
import dev.tpp.debugger.engine.tests.startValues

/** What the traffic list shows. */
enum class Filter(
    /** The words on the button. */
    val label: String,
) {
    /** Everything. */
    ALL("All"),

    /** Calls and their answers. */
    CALLS("Calls"),

    /** What a person should look at. */
    PROBLEMS("Problems"),
}

/** The search, the filter and the pause of the traffic list. */
class TrafficState {
    /** The words that a person looks for. */
    var query: String by mutableStateOf("")

    /** The chosen filter. */
    var filter: Filter by mutableStateOf(Filter.ALL)

    /** The events at the moment of the pause, or null while the list runs. The session goes on meanwhile. */
    var frozen: List<LogEvent>? by mutableStateOf(null)

    /** The events of [all] to show, newest first. */
    fun shown(all: List<LogEvent>): List<LogEvent> = (frozen ?: all).filter { fits(it) && it.matches(query) }.asReversed()

    private fun fits(event: LogEvent): Boolean =
        when (filter) {
            Filter.ALL -> true
            Filter.CALLS -> event.kind == EventKind.CALL
            Filter.PROBLEMS -> event.tone == Tone.BAD
        }
}

/** The forms of the calls of [contract], with what a person typed. */
class FormState(
    private val contract: Contract,
) {
    private val typed = mutableStateMapOf<Pair<Int, String>, String>()

    /** The number of the chosen call, or null when the contract has none. */
    var chosen: Int? by mutableStateOf(contract.calls.firstOrNull()?.id)

    /** The chosen call. */
    val entry: Entry? get() = contract.calls.firstOrNull { it.id == chosen }

    /** What the form of [entry] holds, by the path of the field. */
    fun valuesOf(entry: Entry): Map<String, String> {
        val start = startValues(entry)
        return entry.request.fields.associate { it.path to (typed[entry.id to it.path] ?: start[it.path].orEmpty()) }.filterValues(String::isNotEmpty)
    }

    /** Fills in what the device said, but never over what a person typed. */
    fun fill(
        entry: Entry,
        values: Map<String, String>,
    ) {
        if (values.keys.none { (entry.id to it) in typed }) values.forEach { (path, value) -> typed[entry.id to path] = value }
    }

    /** Keeps what a person typed. */
    fun type(
        entry: Entry,
        path: String,
        value: String,
    ) {
        typed[entry.id to path] = value
    }
}

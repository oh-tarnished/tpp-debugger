package dev.tpp.debugger.engine.log

import dev.tpp.debugger.engine.contract.hex
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The events of a session as text, one JSON object in each line: first what was recorded, then the events, oldest
 * first. Other programs can read it line by line. [protected] says whether the link was; the text holds no key, but it
 * does hold the messages as they were before they were sealed.
 */
fun recordingOf(
    target: String,
    carrier: String,
    contract: String,
    counts: Counts,
    events: List<LogEvent>,
    protected: Boolean = false,
): String =
    buildString {
        val head =
            buildJsonObject {
                put("target", target)
                put("carrier", carrier)
                put("contract", contract)
                put("protected", protected)
                put("received", counts.received)
                put("sent", counts.sent)
                put("sent_again", counts.again)
                put("dropped", counts.dropped)
                put("refused", counts.refused)
                put("reconnects", counts.reconnects)
                put("events", events.size)
            }
        appendLine(head)
        for (event in events) appendLine(buildJsonObject { describe(event) })
    }

private fun JsonObjectBuilder.describe(event: LogEvent) {
    put("ms", event.atMs)
    put("way", event.way?.name?.lowercase())
    put("kind", event.kind.name.lowercase())
    put("name", event.name)
    put("says", event.says)
    put("tone", event.tone.name.lowercase())
    if (event.onPurpose) put("on_purpose", true)
    event.payload?.let { put("bytes", hex(it)) }
    event.decoded?.let { decoded ->
        putJsonArray("fields") {
            for (field in decoded.fields.filterNot { it.group }) {
                add(
                    buildJsonObject {
                        put("name", field.name)
                        put("value", field.value)
                        put("start", field.start)
                        put("end", field.end)
                    },
                )
            }
        }
    }
    if (event.facts.isNotEmpty()) putJsonObject("facts") { event.facts.forEach { put(it.name, it.value) } }
}

package dev.tpp.debugger.engine.log

import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.Entry
import dev.tpp.debugger.engine.wire.Seen
import dev.tpp.debugger.engine.wire.Way
import dev.tpp.link.core.packet.PublishHeader
import dev.tpp.link.core.packet.ReplyHeader
import dev.tpp.link.core.packet.RequestHeader
import dev.tpp.link.core.packet.RitemHeader

private const val BUSY = 1

/** Turns whole messages into events, and knows which answer belongs to which call. The [Tracker] holds its lock around it. */
internal class MessageTracker(
    private val contract: Contract,
    private val carrier: String,
    private val log: EventLog,
    private val clock: () -> Long,
    private val quiet: QuietTopics,
    private val count: (Counts.() -> Counts) -> Unit,
) {
    private class Asked(
        val entry: Entry?,
        val name: String,
        val payload: ByteArray,
        val atMs: Long,
        val onPurpose: Boolean,
        var answers: Int = 0,
    )

    private class Waiting(
        val event: Long,
        val atMs: Long,
    )

    private val calls = HashMap<Pair<Way, Int>, Asked>()
    private val waiting = HashMap<Triple<Way, Int, Int>, Waiting>()
    private val accepted = HashMap<Int, ByteArray>()

    fun lastAccepted(id: Int): ByteArray? = accepted[id]

    /** The connection ended: no answer comes for what was asked before. */
    fun reset() {
        calls.clear()
        waiting.clear()
    }

    fun message(
        way: Way,
        seen: Seen.Message,
        onPurpose: Boolean,
    ) {
        count { if (way == Way.RECEIVED) copy(received = received + 1) else copy(sent = sent + 1) }
        val now = clock()
        val other = if (way == Way.SENT) Way.RECEIVED else Way.SENT
        val event =
            when (val header = seen.header) {
                is PublishHeader -> publish(way, seen, header.id, onPurpose)
                is RequestHeader -> {
                    val entry = contract.entry(header.id)
                    val name = entry?.name ?: "Call ${header.id}"
                    calls[way to header.callId] = Asked(entry, name, seen.payload, now, onPurpose)
                    val more = listOf(Fact("Kind", "Call, waits for an answer"), Fact("Answer wanted in", "${header.deadlineMs} ms"))
                    put(way, EventKind.CALL, name, entry, seen, Look(entry?.request?.decode(seen.payload), more), onPurpose)
                }
                is RitemHeader -> calls[other to header.callId]?.let { asked -> item(way, seen, asked, now) }
                is ReplyHeader -> calls.remove(other to header.callId)?.let { asked -> reply(way, seen, asked, header.status) }
                else -> null
            }
        if (event != null && seen.receipt) waiting[Triple(way, seen.channel, seen.seq)] = Waiting(event, now)
    }

    private fun publish(
        way: Way,
        seen: Seen.Message,
        id: Int,
        onPurpose: Boolean,
    ): Long {
        val entry = contract.entry(id)
        if (way == Way.RECEIVED) quiet.arrived(id, clock())
        val kind = Fact("Kind", if (seen.receipt) "Topic, with a receipt" else "Topic, needs no answer")
        return put(way, EventKind.MESSAGE, entry?.name ?: "Topic $id", entry, seen, Look(entry?.request?.decode(seen.payload), listOf(kind)), onPurpose)
    }

    private fun item(
        way: Way,
        seen: Seen.Message,
        asked: Asked,
        now: Long,
    ): Long {
        val number = ++asked.answers
        val facts = listOf(Fact("Kind", "Answer number $number of a stream"), Fact("After", "${now - asked.atMs} ms"))
        return put(way, EventKind.CALL, asked.name, asked.entry, seen, Look(asked.entry?.reply?.decode(seen.payload), facts), asked.onPurpose)
    }

    private fun reply(
        way: Way,
        seen: Seen.Message,
        asked: Asked,
        status: Int,
    ): Long {
        val facts = listOf(Fact("Kind", "Answer"), Fact("After", "${clock() - asked.atMs} ms"))
        if (status != 0) {
            count { copy(refused = refused + 1) }
            val look = Look(null, facts, "Refused: ${wordsOfStatus(status)}", Tone.BAD)
            return put(way, EventKind.CALL, asked.name, asked.entry, seen, look, asked.onPurpose)
        }
        asked.entry?.let { entry ->
            if (!asked.onPurpose && way == Way.RECEIVED) accepted[entry.id] = asked.payload
            quiet.reset()
        }
        val decoded = if (asked.answers > 0) null else asked.entry?.reply?.decode(seen.payload)
        val says = if (asked.answers > 0) "Finished, ${asked.answers} answers" else "OK, ${decoded?.says ?: "answered"}"
        return put(way, EventKind.CALL, asked.name, asked.entry, seen, Look(decoded, facts, says, Tone.GOOD), asked.onPurpose)
    }

    fun receipt(
        way: Way,
        seen: Seen.Receipt,
    ) {
        if (seen.status == BUSY) return
        val sender = if (way == Way.SENT) Way.RECEIVED else Way.SENT
        val sent = waiting.remove(Triple(sender, seen.channel, seen.seq)) ?: return
        val after = "${clock() - sent.atMs} ms"
        if (seen.status == 0) {
            log.change(sent.event) { it.retold(facts = it.facts + Fact("Receipt", "After $after")) }
        } else {
            count { copy(refused = refused + 1) }
            val why = "Refused: ${wordsOfReceipt(seen.status)}"
            log.change(sent.event) { it.retold(says = why, tone = Tone.BAD, facts = it.facts + Fact("Refused", "After $after")) }
        }
    }

    private fun put(
        way: Way,
        kind: EventKind,
        name: String,
        entry: Entry?,
        seen: Seen.Message,
        look: Look,
        purpose: Boolean,
    ): Long =
        log.add { id ->
            LogEvent(
                id = id,
                atMs = clock(),
                way = way,
                kind = kind,
                name = name,
                says = look.words(seen.payload.size),
                tone = if (look.decoded?.problem != null) Tone.BAD else look.tone,
                payload = seen.payload,
                decoded = look.decoded,
                facts = look.facts + wireFacts(seen, carrier),
                entry = entry?.id,
                onPurpose = purpose,
            )
        }
}

package dev.tpp.debugger.engine.log

import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.Decoded
import dev.tpp.debugger.engine.wire.Seen
import dev.tpp.link.core.packet.HelloPacket

private const val SECOND = 1000

/** What the tracker decided about one message before it becomes an event. */
internal class Look(
    val decoded: Decoded?,
    val facts: List<Fact>,
    val says: String? = null,
    val tone: Tone = Tone.PLAIN,
) {
    fun words(size: Int): String = says ?: decoded?.says ?: "$size bytes that the contract does not name"
}

internal fun wireFacts(
    seen: Seen.Message,
    carrier: String,
): List<Fact> =
    listOf(
        Fact("Over", carrier + if (seen.packets == 1) ", one packet" else ", ${seen.packets} packets"),
        Fact("On the wire", "${seen.size} bytes"),
        Fact("Channel", seen.channel.toString()),
        Fact("Number", seen.seq.toString()),
    )

internal fun helloFacts(
    hello: HelloPacket,
    carrier: String,
): List<Fact> =
    listOf(
        Fact("Kind", "Opens the session"),
        Fact("Over", carrier),
        Fact("Link version", hello.highestVersion.toString()),
        Fact("Largest packet", "${hello.maxPacket} bytes"),
        Fact("Largest message", "${hello.maxMessage} bytes"),
        Fact("Names in the contract", hello.namesCount.toString()),
        Fact("Streams", if (hello.streamWindow > 0) "Yes" else "No"),
        Fact("Asks for protection", if (hello.protects) "Yes" else "No"),
    )

/** Whether the sender wants a protected session: bit 1 of the capabilities (specification of Link, 3.4). */
internal val HelloPacket.protects: Boolean get() = capabilities and SECURE != 0

private const val SECURE = 2

/** Watches every topic of the device for silence, and keeps one event for each silence. */
internal class QuietTopics(
    private val contract: Contract,
    private val log: EventLog,
) {
    private val watches = HashMap<Int, SilenceWatch>()
    private val open = HashMap<Int, Long>()

    fun arrived(
        id: Int,
        now: Long,
    ) {
        val silent = watches.getOrPut(id) { SilenceWatch() }.arrived(now)
        val event = open.remove(id) ?: return
        if (silent != null) log.change(event) { it.retold(says = "Nothing for ${silent / SECOND} s, then it came back") }
    }

    fun tick(
        now: Long,
        onPurpose: Boolean,
    ) {
        for ((id, watch) in watches) {
            val silent = watch.silentFor(now) ?: continue
            val name = contract.entry(id)?.name ?: "topic $id"
            val says = "No $name for ${silent / SECOND} s"
            val event = open[id]
            if (event != null) {
                if (log.find(event)?.says != says) log.change(event) { it.retold(says = says) }
            } else {
                open[id] = log.add { LogEvent(it, now, null, EventKind.PROBLEM, SILENCE, says, Tone.BAD, entry = id, onPurpose = onPurpose) }
            }
        }
    }

    fun reset() {
        watches.values.forEach { it.reset() }
        open.clear()
    }
}

/** The name of the events that report silence. */
const val SILENCE: String = "Silence"

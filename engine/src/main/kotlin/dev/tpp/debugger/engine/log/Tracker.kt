package dev.tpp.debugger.engine.log

import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.wire.PacketReader
import dev.tpp.debugger.engine.wire.Seen
import dev.tpp.debugger.engine.wire.Way
import dev.tpp.debugger.engine.wire.WireWatcher
import dev.tpp.link.core.TransportFacts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Turns what passes on the wire into the events of [log] and into counts, with the names and fields of [contract].
 *
 * @param contract what the two sides speak
 * @param carrier what carries it, in one word, for example Bluetooth
 * @param log where the events go
 * @param clock milliseconds since the session was started
 */
class Tracker(
    private val contract: Contract,
    private val carrier: String,
    private val log: EventLog,
    private val clock: () -> Long,
) : WireWatcher {
    private val countsNow = MutableStateFlow(Counts())
    private var readers = emptyMap<Way, PacketReader>()
    private val quiet = QuietTopics(contract, log)
    private val messages = MessageTracker(contract, carrier, log, clock, quiet) { count(it) }

    /** Whether what happens now is caused by a test or a tool of the app. */
    @Volatile
    var onPurpose: Boolean = false

    /** The size of a unit of the transport, 0 while it is down. */
    @Volatile
    var unitSize: Int = 0
        private set

    /** Whether the last hello of the device asks for a protected session. Anybody could have sent it, so it is a hint only. */
    @Volatile
    var deviceProtects: Boolean = false
        private set

    /** The counts now. */
    val counts: StateFlow<Counts> = countsNow

    /** Must be called with the facts of the transport before anything passes. */
    fun attach(facts: TransportFacts) {
        synchronized(this) { readers = Way.entries.associateWith { PacketReader(facts) } }
    }

    /** The payload of the last call of entry [id] that a person made and the device took, or null. */
    fun lastAccepted(id: Int): ByteArray? = synchronized(this) { messages.lastAccepted(id) }

    /** Looks for silence; call it a few times a second while the session is open. */
    fun tick(): Unit = synchronized(this) { quiet.tick(clock(), onPurpose) }

    /** Writes a line about the session itself. */
    fun note(
        name: String,
        says: String,
        bad: Boolean = false,
    ) {
        val kind = if (bad) EventKind.PROBLEM else EventKind.SESSION
        val tone = if (bad) Tone.BAD else Tone.PLAIN
        log.add { LogEvent(it, clock(), null, kind, name, says, tone, onPurpose = onPurpose) }
    }

    /** The session opened. */
    fun opened(says: String) {
        countsNow.value = countsNow.value.let { it.copy(sessions = it.sessions + 1) }
        note("Session", says)
    }

    override fun up(unitSize: Int) {
        this.unitSize = unitSize
        note("Connection", "$carrier is up, $unitSize bytes at a time")
    }

    override fun down(reason: String?): Unit =
        synchronized(this) {
            unitSize = 0
            readers.values.forEach { it.reset() }
            messages.reset()
            quiet.reset()
            note("Connection", reason ?: "The connection ended", bad = !onPurpose && reason != null)
        }

    override fun unit(
        way: Way,
        bytes: ByteArray,
        lost: Boolean,
        inside: ByteArray?,
    ): Unit =
        synchronized(this) {
            if (lost) {
                count { copy(dropped = dropped + 1) }
                // The phone did send it, so what goes out later is a repeat; what was lost on the way in was never seen.
                if (way == Way.RECEIVED) return
            }
            val reader = readers.getValue(way)
            show(way, bytes, if (inside == null) reader.read(bytes) else reader.readInside(inside, bytes.size))
        }

    /**
     * A sealed packet of [length] bytes arrived and holds [inside], or its seal does not fit and [inside] is null. The
     * wire told about the packet before, but could not say what is in it.
     */
    internal fun opened(
        inside: ByteArray?,
        length: Int,
    ): Unit =
        synchronized(this) {
            val reader = readers.getValue(Way.RECEIVED)
            if (inside != null) return show(Way.RECEIVED, inside, reader.readInside(inside, reader.onTheWire(length)))
            count { copy(dropped = dropped + 1) }
            val facts = listOf(Fact("Reason", "AUTH"), Fact("Size", "${reader.onTheWire(length)} bytes"))
            val says = "The seal of this packet does not fit, so it was not read"
            log.add { LogEvent(it, clock(), Way.RECEIVED, EventKind.PROBLEM, "Unreadable", says, Tone.BAD, facts = facts, onPurpose = onPurpose) }
        }

    private fun show(
        way: Way,
        bytes: ByteArray,
        seen: Seen,
    ) {
        when (seen) {
            is Seen.Hello -> if (seen.again) count { copy(again = again + 1) } else hello(way, seen)
            is Seen.Message -> messages.message(way, seen, onPurpose)
            is Seen.Receipt -> messages.receipt(way, seen)
            is Seen.Unreadable -> unreadable(way, bytes, seen)
            Seen.Again -> count { copy(again = again + 1) }
            Seen.Quiet -> Unit
        }
    }

    private fun count(change: Counts.() -> Counts) {
        countsNow.value = countsNow.value.change()
    }

    private fun hello(
        way: Way,
        seen: Seen.Hello,
    ) {
        if (way == Way.RECEIVED) deviceProtects = seen.packet.protects
        val says = if (way == Way.SENT) "The phone says hello" else "The device says hello"
        val facts = helloFacts(seen.packet, carrier)
        log.add { LogEvent(it, clock(), way, EventKind.SESSION, "HELLO", says, facts = facts, onPurpose = onPurpose) }
    }

    private fun unreadable(
        way: Way,
        bytes: ByteArray,
        seen: Seen.Unreadable,
    ) {
        count { copy(dropped = dropped + 1) }
        val facts = listOf(Fact("Reason", seen.reason), Fact("Size", "${bytes.size} bytes"))
        log.add { LogEvent(it, clock(), way, EventKind.PROBLEM, "Unreadable", "These bytes are no packet of Link", Tone.BAD, bytes, facts = facts) }
    }
}

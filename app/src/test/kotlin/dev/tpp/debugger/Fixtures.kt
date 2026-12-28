package dev.tpp.debugger

import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.Entry
import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.health.Health
import dev.tpp.debugger.engine.log.Counts
import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.log.Fact
import dev.tpp.debugger.engine.log.LogEvent
import dev.tpp.debugger.engine.log.Tone
import dev.tpp.debugger.engine.session.CallResult
import dev.tpp.debugger.engine.session.Outcome
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.tests.TestLine
import dev.tpp.debugger.engine.tests.TestPlan
import dev.tpp.debugger.engine.tests.TestState
import dev.tpp.debugger.engine.wire.Way
import dev.tpp.debugger.model.SessionView
import dev.tpp.debugger.model.Work

/** Sample data for the pictures and the tests of the screens. Nothing of this is in the app. */
object Fixtures {
    private const val NOW = 754_000L
    private val DONE = listOf("21.50 °C", "Answered: 1 ms. Set back to 1000 ms", "Refused: the value is not allowed")
    private val topic = RAW_THERMOMETER.topics.single()
    private val call = RAW_THERMOMETER.calls.single()

    private fun travelled(
        entry: Entry,
        vararg first: Fact,
    ) = first.toList() +
        listOf(
            Fact("Over", "Bluetooth, one packet"),
            Fact("On the wire", "12 bytes"),
            Fact("Channel", entry.channel.toString()),
            Fact("Number", "17"),
        )

    private fun reading(
        id: Long,
        at: Long,
    ): LogEvent {
        val bytes = topic.request.encode(mapOf("centi_c" to "21.${50 + id % 50}"))
        val decoded = topic.request.decode(bytes)
        val facts = travelled(topic, Fact("Kind", "Topic, with a receipt")) + Fact("Receipt", "After 1 ms")
        return LogEvent(id, at, Way.RECEIVED, EventKind.MESSAGE, topic.name, decoded.says, Tone.PLAIN, bytes, decoded, facts, topic.id)
    }

    private fun asked(
        id: Long,
        at: Long,
        ms: String,
        refused: Boolean,
    ): List<LogEvent> {
        val bytes = call.request.encode(mapOf("ms" to ms))
        val decoded = call.request.decode(bytes)
        val words = if (refused) "Refused: the value is not allowed" else "OK, ${decoded.says}"
        val wanted = Fact("Answer wanted in", "${call.deadlineMs} ms")
        val request = travelled(call, Fact("Kind", "Call, waits for an answer"), wanted) + Fact("Receipt", "After 38 ms")
        val answer = travelled(call, Fact("Kind", "Answer"), Fact("After", "41 ms"))
        return listOf(
            LogEvent(id, at, Way.SENT, EventKind.CALL, call.name, decoded.says, Tone.PLAIN, bytes, decoded, request, call.id),
            LogEvent(id + 1, at + 41, Way.RECEIVED, EventKind.CALL, call.name, words, if (refused) Tone.BAD else Tone.GOOD, bytes, decoded.takeIf { !refused }, answer, call.id),
        )
    }

    /** The events of a session, with a refused call when [bad]. */
    fun events(bad: Boolean): List<LogEvent> {
        val readings = List(60) { reading(it + 1L, NOW - 60_000 + it * 1000L) }
        val calls = asked(100, NOW - 30_500, "500", false) + if (bad) asked(110, NOW - 8_500, "0", true) else emptyList()
        return (readings + calls).sortedBy { it.atMs }
    }

    /** A session, over Bluetooth if nothing else is said. */
    fun view(
        contract: Contract = RAW_THERMOMETER,
        status: Status = Status.Open(20_000, sameContract = true),
        bad: Boolean = false,
        events: List<LogEvent> = events(bad),
        tests: List<TestLine> = TestPlan.of(contract).map { TestLine(it.title, it.note, TestState.WAITING) },
        work: Work = Work(),
        name: String = "tpp-thermometer",
        keyId: Int? = null,
        carrier: String = "Bluetooth",
    ): SessionView {
        val counts = if (events.isEmpty()) Counts() else Counts(received = 742, sent = 24, again = 3, dropped = 1, refused = if (bad) 1 else 0, sessions = 2)
        return SessionView(
            name = name,
            carrier = carrier,
            contract = contract,
            status = status,
            health = Health.of(events, counts, status, NOW),
            counts = counts,
            events = events,
            elapsedMs = NOW,
            unitSize = if (status is Status.Open) 244 else 0,
            tests = tests,
            work = work,
            keyId = keyId,
        )
    }

    /** The bytes of a test file. */
    fun file(name: String): ByteArray = checkNotNull(javaClass.getResourceAsStream("/contracts/$name")) { name }.use { it.readBytes() }

    /** A contract with two services, as a person would add it. */
    fun twoServices(): Contract = ProtoContract.read(file("two.binpb"), file("two.link.json"), own = true)

    /** Two ends of a call. */
    fun results(): List<CallResult> =
        listOf(
            CallResult(call, Outcome.REFUSED, "the value is not allowed", emptyList(), 41),
            CallResult(call, Outcome.ANSWERED, "500 ms", listOf(call.reply.decode(byteArrayOf(-12, 1, 0, 0))), 39),
        )

    /** The tests in the middle of a run. */
    fun running(): List<TestLine> =
        TestPlan.of(RAW_THERMOMETER).mapIndexed { at, case ->
            val state = if (at < 3) TestState.PASSED else if (at == 3) TestState.RUNNING else TestState.WAITING
            TestLine(case.title, DONE.getOrElse(at) { case.note }, state)
        }
}

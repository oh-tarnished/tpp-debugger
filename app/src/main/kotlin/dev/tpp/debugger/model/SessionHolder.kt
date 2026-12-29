package dev.tpp.debugger.model

import dev.tpp.debugger.engine.contract.BadValue
import dev.tpp.debugger.engine.contract.Entry
import dev.tpp.debugger.engine.contract.colorFields
import dev.tpp.debugger.engine.contract.colorFor
import dev.tpp.debugger.engine.contract.colorReader
import dev.tpp.debugger.engine.firmware.Firmware
import dev.tpp.debugger.engine.health.Health
import dev.tpp.debugger.engine.log.LogEvent
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.Outcome
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.tests.BreakIt
import dev.tpp.debugger.engine.tests.TestRunner
import dev.tpp.debugger.engine.tests.Trouble
import dev.tpp.debugger.engine.tests.startValues
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val REFRESH_MS = 250L
private const val KEEP_MS = 2000L
private const val KEEP_RESULTS = 20

/** The rest after each call while a finger moves. */
private const val BETWEEN_MOVES_MS = 60L

/** How long a goodbye waits for a stopped test to set the device back. */
private const val SET_BACK_MS = 5000L

/** One session with what the screens keep about it. It outlives the screens. */
class SessionHolder(
    /** The session. */
    val session: DebugSession,
    private val scope: CoroutineScope,
    /** The key that this session was started with, or null. */
    val key: KeptKey? = null,
) {
    private val runner = TestRunner(session)
    private val breaker = BreakIt(session)
    private val work = MutableStateFlow(Work())
    private var testJob: Job? = null
    private val moves = Channel<Pair<Entry, ByteArray>>(Channel.CONFLATED)
    private val followJob: Job = scope.launch { followMoves() }

    /** The firmware of the board. */
    val firmware: Firmware = Firmware(session)

    /** What the traffic list is showing. */
    val traffic: TrafficState = TrafficState()

    /** What is filled in on the calls screen. */
    val form: FormState = FormState(session.contract)

    private val colorJob: Job = scope.launch { startAtItsColor() }

    /** The session now, renewed four times a second while somebody looks. */
    val view: StateFlow<SessionView> =
        flow {
            while (true) {
                emit(look())
                delay(REFRESH_MS)
            }
        }.stateIn(scope, SharingStarted.WhileSubscribed(KEEP_MS), look())

    private fun look(): SessionView {
        val events = session.log.snapshot()
        val counts = session.tracker.counts.value
        val status = session.status.value
        val now = session.elapsedMs()
        return SessionView(
            name = session.target.name,
            carrier = session.target.carrier.word,
            contract = session.contract,
            status = status,
            health = Health.of(events, counts, status, now),
            counts = counts,
            events = events,
            elapsedMs = now,
            unitSize = session.tracker.unitSize,
            tests = runner.lines.value,
            work = work.value,
            keyId = key?.id,
        )
    }

    /** Starts all tests, or stops them when they run. */
    fun toggleTests() {
        if (work.value.testing) {
            testJob?.cancel()
            return
        }
        if (work.value.busy) return
        work.update { it.copy(testing = true) }
        testJob =
            scope.launch {
                try {
                    runner.run()
                } finally {
                    work.update { it.copy(testing = false) }
                }
            }
    }

    /** Makes [trouble] once. */
    fun cause(trouble: Trouble) {
        if (work.value.busy) return
        work.update { it.copy(causing = trouble) }
        scope.launch {
            try {
                val result = breaker.cause(trouble)
                work.update { it.copy(troubles = (listOf(result) + it.troubles).take(KEEP_RESULTS)) }
            } finally {
                work.update { it.copy(causing = null) }
            }
        }
    }

    /** Loses [percent] of 100 packets from now on. */
    fun lose(percent: Int) {
        session.faults.losePercent = percent
        work.update { it.copy(losePercent = percent) }
    }

    /** Holds every packet back for [ms] from now on. */
    fun slowDown(ms: Long) {
        session.faults.delayMs = ms
        work.update { it.copy(delayMs = ms) }
    }

    /** Calls [entry] with what the form holds; does nothing when the form cannot become a message. */
    fun call(entry: Entry) {
        try {
            send(entry, entry.request.encode(form.valuesOf(entry)))
        } catch (impossible: BadValue) {
            // the form shows why, and its button is off
        }
    }

    /**
     * Calls [entry] with what the form holds while a finger moves: one call at a time, and the newest value wins, so the
     * last one is always sent. Only a call that did not work is added to the answers.
     */
    fun follow(entry: Entry) {
        val payload =
            try {
                entry.request.encode(form.valuesOf(entry))
            } catch (impossible: BadValue) {
                return
            }
        moves.trySend(entry to payload)
    }

    private suspend fun followMoves() {
        for ((entry, payload) in moves) {
            val result = session.call(entry, payload)
            if (result.outcome != Outcome.ANSWERED) work.update { it.copy(results = (listOf(result) + it.results).take(KEEP_RESULTS)) }
            delay(BETWEEN_MOVES_MS)
        }
    }

    /** Sends the call of [event] once more, with the same bytes. */
    fun sendAgain(event: LogEvent) {
        val entry = session.contract.calls.firstOrNull { it.id == event.entry } ?: return
        send(entry, event.payload ?: return)
    }

    private fun send(
        entry: Entry,
        payload: ByteArray,
    ) {
        work.update { it.copy(calling = true) }
        scope.launch {
            try {
                val result = session.call(entry, payload)
                work.update { it.copy(results = (listOf(result) + it.results).take(KEEP_RESULTS)) }
            } finally {
                work.update { it.copy(calling = false) }
            }
        }
    }

    /** Puts a mark into the traffic. */
    fun mark(): Unit = session.tracker.note("Mark", "You marked this moment")

    /** Once the session is open, the sliders for a color start at the color that the device shows. */
    private suspend fun startAtItsColor() {
        val reader = session.contract.colorReader() ?: return
        val from = reader.reply.colorFields() ?: return
        session.status.first { it is Status.Open && it.sameContract }
        val said = session.call(reader, reader.request.encode(startValues(reader))).answers.lastOrNull() ?: return
        for (entry in session.contract.calls) {
            val into = entry.request.colorFields() ?: continue
            said.colorFor(from, into)?.let { form.fill(entry, it) }
        }
    }

    /** Ends the session; what it recorded stays. */
    suspend fun close() {
        followJob.cancel()
        colorJob.cancel()
        testJob?.cancel()
        withTimeoutOrNull(SET_BACK_MS) { testJob?.join() }
        session.close()
    }
}

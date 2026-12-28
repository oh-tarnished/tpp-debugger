package dev.tpp.debugger.engine.session

import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.Entry
import dev.tpp.debugger.engine.log.EventLog
import dev.tpp.debugger.engine.log.Tracker
import dev.tpp.debugger.engine.wire.Faults
import dev.tpp.debugger.engine.wire.WatchedTransport
import dev.tpp.link.DownReason
import dev.tpp.link.Link
import dev.tpp.link.LinkClosed
import dev.tpp.link.LinkNotice
import dev.tpp.link.LinkState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TICK_MS = 250L
private const val CLOSE_LIMIT_MS = 2000L

/**
 * One target that is being debugged: its link, and everything that is known about it. It holds no screen.
 *
 * @property target what is connected
 * @property contract what it speaks
 * @param connector opens the link
 * @param parent the scope that ends the session with it; its dispatcher runs the link
 * @param now a clock in milliseconds that never goes back
 * @property faults what gets in the way, on purpose
 */
class DebugSession(
    val target: Target,
    val contract: Contract,
    private val connector: Connector,
    parent: CoroutineScope,
    private val now: () -> Long,
    val faults: Faults = Faults(),
) {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[kotlinx.coroutines.Job]))
    private val began = now()
    private val statusNow = MutableStateFlow<Status>(Status.Connecting(0, lostBefore = false))
    private var link: Link? = null

    /** Everything that happened. */
    val log: EventLog = EventLog()

    /** Reads the wire and counts. */
    val tracker: Tracker = Tracker(contract, target.carrier.word, log, ::elapsedMs)

    /** How the connection is doing. */
    val status: StateFlow<Status> = statusNow

    /** The time since the session was started, in milliseconds. */
    fun elapsedMs(): Long = now() - began

    /** Connects. Call it once. */
    fun start() {
        tracker.note("Connection", "Connecting over ${target.carrier.word}")
        scope.launch {
            try {
                val opened =
                    connector.connect(target, contract.config, scope) { inner ->
                        tracker.attach(inner.facts)
                        WatchedTransport(inner, tracker, faults, ::explain)
                    }
                link = opened
                follow(opened)
            } catch (problem: ConnectProblem) {
                tracker.note("Connection", problem.message.orEmpty(), bad = true)
                statusNow.value = Status.Failed(problem)
            }
        }
    }

    // An old key does not mend by itself, so the session says so instead of trying forever.
    private fun explain(reason: DownReason): String {
        val problem = connector.explain(reason)
        if (problem.kind == ProblemKind.OLD_PAIRING) statusNow.value = Status.Failed(problem)
        return problem.message.orEmpty()
    }

    // The collectors start without a dispatch, so that they listen before the session opens.
    private fun follow(link: Link) {
        for (topic in contract.topics) listen { link.subscribe(topic.channel, topic.id).collect { } }
        listen { link.state.collect(::changed) }
        listen { link.events.collect(::noticed) }
        listen {
            while (true) {
                if (statusNow.value is Status.Open) tracker.tick()
                delay(TICK_MS)
            }
        }
    }

    private fun listen(block: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                block()
            } catch (closed: LinkClosed) {
                // the link was closed: nothing more comes
            }
        }
    }

    private fun changed(state: LinkState) {
        val before = statusNow.value
        statusNow.value =
            when (state) {
                is LinkState.Open -> {
                    val same = state.schemasEqual && state.namesAgreed == contract.config.namesCount
                    tracker.opened(if (same) "The session is open" else "The session is open, but the contracts differ")
                    Status.Open(elapsedMs(), same)
                }
                LinkState.Incompatible -> Status.Refused("The device speaks another version of Link")
                is LinkState.Established ->
                    state.refused?.let { Status.Refused("The device refused the session: ${it.name}") } ?: before.waiting()
                LinkState.Closed, LinkState.Connecting -> before.waiting()
            }
    }

    private fun Status.waiting(): Status =
        when (this) {
            is Status.Open -> {
                tracker.note("Session", "The session was lost", bad = !tracker.onPurpose)
                Status.Connecting(elapsedMs(), lostBefore = true)
            }
            is Status.Connecting, Status.Ended, is Status.Failed -> this
            is Status.Refused -> Status.Connecting(elapsedMs(), lostBefore = true)
        }

    private fun noticed(notice: LinkNotice) {
        if (notice is LinkNotice.TransportFault) tracker.note("Connection", "Fault: ${notice.cause.message}", bad = true)
    }

    /** Calls [entry] with the bytes [payload]. It never throws for a failed call. */
    suspend fun call(
        entry: Entry,
        payload: ByteArray,
    ): CallResult = Caller(tracker, ::elapsedMs).call(link, entry, payload)

    /** Waits until the session is open; false when it did not open in [limitMs]. */
    suspend fun awaitOpen(limitMs: Long): Boolean =
        withTimeoutOrNull(limitMs) { statusNow.first { it is Status.Open || it is Status.Failed || it is Status.Ended } } is Status.Open

    /** Lets nothing pass for [forMs]: Link sees the connection end, and starts a new session after it. */
    suspend fun cut(forMs: Long) {
        try {
            faults.cut = true
            withTimeoutOrNull(forMs) { statusNow.first { it !is Status.Open } }
            delay(forMs)
        } finally {
            faults.cut = false
        }
    }

    /** Says goodbye to the device, closes the connection and stops everything. */
    suspend fun close() {
        statusNow.value = Status.Ended
        try {
            faults.cut = false
            withTimeoutOrNull(CLOSE_LIMIT_MS) { link?.close() }
        } catch (stopped: CancellationException) {
            throw stopped
        } finally {
            scope.cancel()
        }
    }
}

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
 * @param key protects the link, or null for a link that is not protected; the session overwrites it when it ends
 */
class DebugSession(
    val target: Target,
    val contract: Contract,
    private val connector: Connector,
    parent: CoroutineScope,
    private val now: () -> Long,
    val faults: Faults = Faults(),
    private val key: LinkKey? = null,
) {
    internal val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[kotlinx.coroutines.Job]))
    private val began = now()
    internal var link: Link? = null
        private set

    /** The number of the key that this session uses, or null when the link is not protected. */
    val keyId: Int? = key?.id

    /** Everything that happened. */
    val log: EventLog = EventLog()

    /** Reads the wire and counts. */
    val tracker: Tracker = Tracker(contract, target.carrier.word, log, ::elapsedMs)

    private val keeper = StatusKeeper(tracker, contract.config.namesCount, isProtected = key != null, ::elapsedMs)

    /** How the connection is doing. */
    val status: StateFlow<Status> = keeper.status

    /** The time since the session was started, in milliseconds. */
    fun elapsedMs(): Long = now() - began

    /** Connects. Call it once. */
    fun start() {
        tracker.note("Connection", "Connecting over ${target.carrier.word}")
        scope.launch {
            try {
                val protection = key?.protection(tracker::opened)
                val opened =
                    connector.connect(target, contract.config.copy(security = protection?.config), scope) { inner ->
                        tracker.attach(inner.facts)
                        WatchedTransport(inner, tracker, faults, ::explain) { protection?.crypto?.insideOf(it) }
                    }
                link = opened
                follow(opened)
            } catch (problem: ConnectProblem) {
                tracker.note("Connection", problem.message.orEmpty(), bad = true)
                keeper.end(Status.Failed(problem))
            }
        }
    }

    // An old key or a pulled cable does not mend by itself, so the session says so instead of trying forever.
    private fun explain(reason: DownReason): String {
        val problem = connector.explain(reason)
        if (problem.kind == ProblemKind.OLD_PAIRING || problem.kind == ProblemKind.CABLE) keeper.end(Status.Failed(problem))
        return problem.message.orEmpty()
    }

    // The collectors start without a dispatch, so that they listen before the session opens.
    private fun follow(link: Link) {
        for (topic in contract.topics) listen { link.subscribe(topic.channel, topic.id).collect { } }
        listen { link.state.collect(keeper::changed) }
        listen { link.events.collect(::noticed) }
        listen {
            while (true) {
                if (status.value is Status.Open) tracker.tick()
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

    private fun noticed(notice: LinkNotice) {
        when (notice) {
            is LinkNotice.TransportFault -> tracker.note("Connection", "Fault: ${notice.cause.message}", bad = true)
            is LinkNotice.Event -> refusalIn(notice.event, keyId ?: 0)?.let { why -> if (link?.state?.value !is LinkState.Open) keeper.refuse(why) }
        }
    }

    /** Calls [entry] with the bytes [payload]. It never throws for a failed call. */
    suspend fun call(
        entry: Entry,
        payload: ByteArray,
    ): CallResult = Caller(tracker, ::elapsedMs).call(link, entry, payload)

    /** Waits until the session is open; false when it did not open in [limitMs]. */
    suspend fun awaitOpen(limitMs: Long): Boolean =
        withTimeoutOrNull(limitMs) { status.first { it is Status.Open || it is Status.Failed || it is Status.Ended } } is Status.Open

    /** Lets nothing pass for [forMs]: Link sees the connection end, and starts a new session after it. */
    suspend fun cut(forMs: Long) {
        try {
            faults.cut = true
            withTimeoutOrNull(forMs) { status.first { it !is Status.Open } }
            delay(forMs)
        } finally {
            faults.cut = false
        }
    }

    /** Says goodbye to the device, closes the connection and stops everything. */
    suspend fun close() {
        keeper.end(Status.Ended)
        try {
            faults.cut = false
            withTimeoutOrNull(CLOSE_LIMIT_MS) { link?.close() }
        } catch (stopped: CancellationException) {
            throw stopped
        } finally {
            scope.cancel()
            key?.wipe()
        }
    }
}

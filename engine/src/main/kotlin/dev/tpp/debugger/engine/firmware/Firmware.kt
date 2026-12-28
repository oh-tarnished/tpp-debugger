package dev.tpp.debugger.engine.firmware

import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.updates.DeviceStatus
import dev.tpp.updates.RunEnd
import dev.tpp.updates.RunOptions
import dev.tpp.updates.Updates
import dev.tpp.updates.UpdatesHost
import dev.tpp.updates.UpdatesOptions
import dev.tpp.updates.UpdatesTimings
import dev.tpp.updates.core.Decision
import dev.tpp.updates.history
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/** How long the board may take to start a new version, or to go back. */
private val PATIENCE = 5.minutes
private const val KEPT_ATTEMPTS = 16
private const val MILLIS = 1000L

/**
 * Updates the firmware of the board that [session] talks to, with the host of runtime-kotlin's updates. The board is asked
 * about everything, so nothing has to be kept on the phone: an update that was interrupted goes on where the board is.
 * [pollMs] is the time between two questions while it waits. It does one thing at a time: a request while it is busy does nothing, only a look makes room. Installing and keeping are never done by itself.
 */
class Firmware(
    private val session: DebugSession,
    pollMs: Long = 1000,
) {
    private val timings = UpdatesTimings(pollInterval = pollMs.milliseconds)
    private val now = MutableStateFlow(FirmwareView())
    private var host: UpdatesHost? = null
    private var job: Job? = null

    /** What is known now. */
    val view: StateFlow<FirmwareView> = now

    /** Asks the board how it is, and what it remembers. */
    fun look(): Unit = work(Doing.LOOKING) { }

    /** Sends [release], or the rest of it, and ends when the board has checked it. It does not install it. */
    fun send(release: FirmwareRelease): Unit =
        work(Doing.SENDING) { host ->
            val open = show(host.status()).attempt?.takeIf { !it.stage.ended && it.stage != Stage.UNKNOWN }
            if (open != null && open.fingerprint != release.fingerprint) throw Stopped("The board still has an update to ${open.to}. Cancel that one first.")
            if (open?.stage == Stage.TRIAL || open?.stage == Stage.RESTARTING) throw Stopped("The board has this image already.")
            val id = open?.id ?: Random.nextInt(1, Int.MAX_VALUE)
            coroutineScope {
                val watch = launch { watch(host, id) }
                val record = host.run(release.update, id, RunOptions(autoConfirm = false, until = RunEnd.READY))
                watch.cancel()
                wordsOf(record)?.let { throw Stopped(it) }
            }
        }

    /** Lets the board start the new version of [attempt]. Ask the person first: the board restarts. */
    fun install(attempt: Attempt): Unit =
        work(Doing.INSTALLING) { host ->
            val answer = host.apply(attempt.id)
            if (answer.decision == Decision.REFUSED) throw Stopped(wordsOf(answer.reason) ?: "The board does not install it, and gives no reason.")
            follow(host, attempt.id, "The board did not start the new version in time.") { it == Stage.TRIAL || it.ended }
        }

    /** Tells the board that the new version of [attempt] stays. */
    fun keep(attempt: Attempt): Unit =
        work(Doing.KEEPING) { host ->
            host.confirm(attempt.id)
            follow(host, attempt.id, "The board still checks the new version.") { it.ended }
        }

    /** Lets the board start the version again that ran before [attempt]. */
    fun goBack(attempt: Attempt): Unit =
        work(Doing.GOING_BACK) { host ->
            host.revert(attempt.id)
            follow(host, attempt.id, "The board did not go back in time.") { it.ended }
        }

    /** Ends [attempt], which was not installed; the board forgets the image. */
    fun cancel(attempt: Attempt): Unit = work(Doing.CANCELLING) { host -> host.cancel(attempt.id) }

    /** Stops what the app does. The board keeps what it has. */
    fun stop() {
        job?.cancel()
    }

    /** Does [step] unless something else than a look runs, and asks the board afterwards how it is. */
    @Synchronized
    private fun work(
        doing: Doing,
        step: suspend (UpdatesHost) -> Unit,
    ) {
        val before = job?.takeIf { it.isActive }
        if (before != null && (now.value.doing != Doing.LOOKING || doing == Doing.LOOKING)) return
        before?.cancel()
        now.update { it.copy(doing = doing, problem = if (doing == Doing.LOOKING) it.problem else null) }
        job =
            session.scope.launch {
                try {
                    before?.join()
                    val host = hostOf() ?: throw Stopped("There is no connection to the board.")
                    val problem = problemOf { step(host) }
                    val later = problemOf { refresh(host) }
                    if (doing != Doing.LOOKING || later != null) now.update { it.copy(problem = problem ?: later) }
                } catch (none: Stopped) {
                    now.update { it.copy(problem = none.message) }
                } finally {
                    ended(coroutineContext.job)
                }
            }
    }

    @Synchronized
    private fun ended(which: Job) {
        if (job === which) now.update { it.copy(doing = null, bytesPerSecond = 0) }
    }

    // What a board sends is not to be trusted, so everything that goes wrong while it is read is a problem to show.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun problemOf(step: suspend () -> Unit): String? =
        try {
            step()
            null
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (failure: Exception) {
            wordsOf(failure)
        }

    private fun hostOf(): UpdatesHost? =
        host ?: session.link?.let { link ->
            // An event that cannot be read ends the listening and nothing else: the board is asked anyway.
            val quiet = session.scope + CoroutineExceptionHandler { _, _ -> }
            Updates.use(link, quiet, UpdatesOptions(Sha256Jca, session.target.name, timings = timings)).also { host = it }
        }

    private fun show(status: DeviceStatus): FirmwareView {
        now.update { it.copy(board = boardOf(status.device), attempt = status.attempt?.let(::attemptOf)) }
        return now.value
    }

    private suspend fun refresh(host: UpdatesHost) {
        show(host.status())
        val history = host.history(KEPT_ATTEMPTS).map(::attemptOf)
        now.update { it.copy(history = history) }
    }

    /** Asks the board about the update [id] once a second while its image goes out, because it need not say so itself. */
    private suspend fun watch(
        host: UpdatesHost,
        id: Int,
    ) {
        var first: Pair<Long, Long>? = null
        while (true) {
            delay(timings.pollInterval)
            problemOf {
                val status = host.status(id)
                val offset = status.attempt?.offset ?: return@problemOf
                show(status)
                val at = session.elapsedMs()
                val (began, from) = first ?: (at to offset).also { first = it }
                if (at > began) now.update { it.copy(bytesPerSecond = (offset - from) * MILLIS / (at - began)) }
            }
        }
    }

    private suspend fun follow(
        host: UpdatesHost,
        id: Int,
        late: String,
        done: (Stage) -> Boolean,
    ) {
        withTimeoutOrNull(PATIENCE) {
            while (true) {
                val attempt = show(host.status(id)).attempt ?: throw Stopped("The board forgot the update.")
                if (done(attempt.stage)) break
                delay(timings.pollInterval)
            }
        } ?: throw Stopped(late)
    }
}

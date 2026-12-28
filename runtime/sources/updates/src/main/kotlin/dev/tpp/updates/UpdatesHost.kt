package dev.tpp.updates

import dev.tpp.link.Link
import dev.tpp.updates.core.AttemptRecord
import dev.tpp.updates.core.Decision
import dev.tpp.updates.core.ImageSource
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import tpp.updates.v1.link.UpdatesLink
import kotlin.time.Duration

private const val EVENT_BUFFER = 256
private val ENDED = setOf(UpdateState.FAILED, UpdateState.CONFIRMED, UpdateState.ROLLED_BACK)

/**
 * The updater's side of the updates service over one Link: it offers a release, sends the image, applies it, confirms
 * or reverts it
 * and records what happened. It holds no key and no policy: the signature check is the application's
 * [UpdatesOptions.verifier],
 * and the decision to update is the application's.
 *
 * Every step can be repeated after a lost reply (service.md section 5): a method that gets no answer waits for the
 * session and
 * reads the status or repeats, up to `timings.repeats` times, and then throws [DeviceUnreachable].
 */
public class UpdatesHost internal constructor(
    private val link: Link,
    scope: CoroutineScope,
    private val options: UpdatesOptions,
    private val owned: Boolean,
) {
    private val flow = MutableSharedFlow<UpdateEvent>(extraBufferCapacity = EVENT_BUFFER)
    private val state = MutableStateFlow<UploadProgress?>(null)
    private val recorder = Recorder(options, flow)
    internal val calls = Calls(link, UpdatesLink.use(link, updatesCodecs()), options, recorder)
    private val offers = Offers(calls, recorder)
    private val uploader = Uploader(calls, recorder, state, flow)
    private val course = Course(calls, recorder, offers, uploader)
    private val subscriptions: List<Job> = Topics(calls, recorder, flow, state).listen(scope)

    /**
     * What the device published and what the host did, newest last; a lost event costs nothing, the status is the
     * truth.
     */
    public val events: SharedFlow<UpdateEvent> get() = flow

    /** The latest progress of the attempt that is being sent; null before the first read. */
    public val progress: StateFlow<UploadProgress?> get() = state

    /** InspectUpdateStatus: the device and its latest attempt, or the attempt named by [attemptId]. */
    public suspend fun status(attemptId: Int = 0): DeviceStatus = calls.inspect(attemptId)

    /**
     * OfferUpdate: the host checks the release first (manifest.md steps 1 to 5, the signature when the options hold a
     * verifier, and
     * the image against the manifest), and a refusal of its own is an [OfferResult] with [OfferResult.refusedByHost].
     *
     * @param hostChecks false: the host's checks are skipped, so that the device's reason is seen
     * @throws ImageMismatch when the image is not the one that the manifest describes
     */
    public suspend fun offer(
        release: UpdateRelease,
        attemptId: Int,
        preferredChunk: Int = 0,
        hostChecks: Boolean = true,
    ): OfferResult = offers.offer(release, attemptId, preferredChunk, hostChecks)

    /**
     * UploadImage: sends [image] from the offset that the device reports, until it has every byte or the attempt
     * ends.
     */
    public suspend fun upload(
        attemptId: Int,
        image: ImageSource,
    ): UploadOutcome {
        val chunk = offers.chunks[attemptId] ?: offers.chunkOf(calls.inspect(attemptId).device.maxChunk)
        return uploader.upload(attemptId, chunk, image)
    }

    /**
     * ApplyUpdate of a READY attempt; the device restarts afterwards. A repeat after a lost reply reads the status
     * first.
     */
    public suspend fun apply(
        attemptId: Int,
        rebootDelay: Duration = Duration.ZERO,
    ): ApplyResult {
        val result = calls.apply(attemptId, rebootDelay)
        if (result.decision != Decision.REFUSED) {
            recorder.update(attemptId) { it.copy(state = result.state) }
            recorder.time(attemptId, "applied", first = true)
        }
        return result
    }

    /** ConfirmUpdate; a repeat of a confirmed attempt answers CONFIRMED. */
    public suspend fun confirm(attemptId: Int): UpdateState {
        val state =
            calls.settle("ConfirmUpdate", attemptId, setOf(UpdateState.CONFIRMED)) {
                calls.service.confirmUpdate(msg("ConfirmUpdateRequest", "attempt_id" to attemptId))
            }
        return course.closing.settled(attemptId, state, UpdateReason.UNSPECIFIED)
    }

    /** RevertUpdate of a trial; a repeat of a rolled-back attempt answers ROLLED_BACK. */
    public suspend fun revert(attemptId: Int): UpdateState {
        val state =
            calls.settle("RevertUpdate", attemptId, setOf(UpdateState.ROLLED_BACK)) {
                calls.service.revertUpdate(msg("RevertUpdateRequest", "attempt_id" to attemptId))
            }
        return course.closing.settled(attemptId, state, UpdateReason.HOST_ROLLBACK)
    }

    /** CancelUpdate of an attempt from OFFERED to READY; an ended attempt answers the state it has. */
    public suspend fun cancel(attemptId: Int): UpdateState {
        val state =
            calls.settle("CancelUpdate", attemptId, ENDED) {
                calls.service.cancelUpdate(msg("CancelUpdateRequest", "attempt_id" to attemptId))
            }
        return course.closing.settled(attemptId, state, UpdateReason.CANCELLED)
    }

    /**
     * The whole course of [release] as attempt [attemptId]: offer, upload, wait for READY, apply, wait for the trial,
     * confirm when the device lets the host (and [RunOptions.autoConfirm] is true), wait for the end. The record that
     * the sink got last is returned. [options] say whether the host confirms, where the run stops and what the offer
     * asks for. An attempt that an earlier host began is taken up where the device holds it.
     */
    public suspend fun run(
        release: UpdateRelease,
        attemptId: Int,
        options: RunOptions = RunOptions(),
    ): AttemptRecord = course.run(release, attemptId, options)

    /**
     * Reconciles the [open] records with the device (tracking.md section 4) after a connect; returns every record the
     * host holds.
     */
    public suspend fun sync(open: List<AttemptRecord> = emptyList()): List<AttemptRecord> {
        val syncer = Syncer(calls, recorder, course)
        return syncer.sync(open)
    }

    /** Stops the subscriptions; closes the link when the host opened it. */
    public suspend fun close() {
        subscriptions.forEach { it.cancel() }
        if (owned) link.close()
    }
}

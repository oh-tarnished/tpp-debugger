package dev.tpp.updates

import dev.tpp.updates.core.AttemptOutcome
import dev.tpp.updates.core.AttemptRecord
import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.Capabilities
import dev.tpp.updates.core.Decision
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/** The states from which the course goes on after the last byte: the host's own turn, or an earlier host's. */
private val AFTER_UPLOAD = setOf(UpdateState.READY, UpdateState.SWITCHING, UpdateState.TRIAL)

/** The whole course of one attempt, from the offer to the end (states.md section 2), and what follows each wait. */
internal class Course(
    private val calls: Calls,
    private val recorder: Recorder,
    private val offers: Offers,
    private val uploader: Uploader,
) {
    private val options get() = calls.options

    /** How the record of an attempt is closed. */
    val closing = Closing(recorder)

    /**
     * Offers [release] as attempt [attemptId], uploads, applies, and waits until the attempt has ended. Every step is
     * the one of [UpdatesHost], so a lost reply or a cut session is repeated or read first. An attempt that an earlier
     * host began is taken up where the device holds it: its offer is answered ALREADY_ACCEPTED, and the course goes on
     * from the state of the device (the upload from its offset, the apply when it is READY, the wait for the trial when
     * it is SWITCHING, the trial when it runs, the end when it has ended).
     */
    suspend fun run(
        release: UpdateRelease,
        attemptId: Int,
        plan: RunOptions,
    ): AttemptRecord {
        val offer = offers.offer(release, attemptId, plan.preferredChunk, plan.hostChecks)
        if (offer.accepted) {
            try {
                step(release, attemptId, offer, plan)
            } catch (e: DeviceUnreachable) {
                recorder.update(attemptId) { it.ended(AttemptOutcome.UNREACHABLE, UpdateReason.UNSPECIFIED) }
                recorder.time(attemptId, "ended")
                throw e
            }
        }
        return checkNotNull(recorder.get(attemptId))
    }

    private suspend fun step(
        release: UpdateRelease,
        attemptId: Int,
        offer: OfferResult,
        plan: RunOptions,
    ) {
        val chunk = offers.chunks[attemptId] ?: offer.chunkSize
        val sent = uploader.upload(attemptId, chunk, release.image)
        when (sent) {
            is UploadOutcome.Ended -> closing.endedAs(attemptId, sent.state, sent.reason)
            is UploadOutcome.Stalled -> closing.close(attemptId, AttemptOutcome.STALLED, UpdateReason.UNSPECIFIED)
            UploadOutcome.Unsupported -> closing.close(attemptId, AttemptOutcome.UNSUPPORTED, UpdateReason.UNSPECIFIED)
            is UploadOutcome.Complete -> afterUpload(attemptId, plan)
        }
    }

    private suspend fun afterUpload(
        attemptId: Int,
        plan: RunOptions,
    ) {
        recorder.time(attemptId, "last_byte")
        val seen = await(attemptId, AFTER_UPLOAD, options.timings.verifyTimeout)
        when (seen?.state) {
            UpdateState.READY -> applyIt(attemptId, seen, plan)
            UpdateState.SWITCHING -> waitForTrial(attemptId, plan)
            UpdateState.TRIAL -> trialSeen(attemptId, seen, plan)
            else -> closing.finish(attemptId, seen)
        }
    }

    private suspend fun applyIt(
        attemptId: Int,
        ready: AttemptStatus,
        plan: RunOptions,
    ) {
        recorder.time(attemptId, "verified")
        if (plan.until == RunEnd.READY) return closing.stopAt(attemptId, ready)
        val applied = calls.apply(attemptId, Duration.ZERO)
        if (applied.decision == Decision.REFUSED) return closing.close(attemptId, AttemptOutcome.FAILED, applied.reason)
        recorder.time(attemptId, "applied")
        recorder.update(attemptId) { it.copy(state = applied.state) }
        waitForTrial(attemptId, plan)
    }

    private suspend fun waitForTrial(
        attemptId: Int,
        plan: RunOptions,
    ) {
        val trial = await(attemptId, setOf(UpdateState.TRIAL), options.timings.trialTimeout)
        if (trial?.state == UpdateState.TRIAL) trialSeen(attemptId, trial, plan) else closing.finish(attemptId, trial)
    }

    private suspend fun trialSeen(
        attemptId: Int,
        trial: AttemptStatus,
        plan: RunOptions,
    ) {
        recorder.time(attemptId, "trial_seen")
        if (plan.until == RunEnd.TRIAL) return closing.stopAt(attemptId, trial)
        if (plan.until == RunEnd.REVERT) return revertTrial(attemptId)
        val info = calls.inspect(attemptId).device
        if (plan.autoConfirm && info.capabilities and Capabilities.CONFIRM_HOST != 0) {
            calls.settle("ConfirmUpdate", attemptId, setOf(UpdateState.CONFIRMED)) {
                calls.service.confirmUpdate(msg("ConfirmUpdateRequest", "attempt_id" to attemptId))
            }
        }
        closing.finish(attemptId, await(attemptId, setOf(UpdateState.CONFIRMED), options.timings.trialTimeout))
    }

    private suspend fun revertTrial(attemptId: Int) {
        val state =
            calls.settle("RevertUpdate", attemptId, setOf(UpdateState.ROLLED_BACK)) {
                calls.service.revertUpdate(msg("RevertUpdateRequest", "attempt_id" to attemptId))
            }
        closing.settled(attemptId, state, UpdateReason.HOST_ROLLBACK)
    }

    /** Reads the status until the attempt is in one of [states] or has ended, or [limit] is over; null when it is. */
    suspend fun await(
        attemptId: Int,
        states: Set<UpdateState>,
        limit: Duration,
    ): AttemptStatus? =
        withTimeoutOrNull(limit) {
            var now = read(attemptId)
            while (now != null && now.state !in states && !now.ended) {
                delay(options.timings.pollInterval)
                now = read(attemptId)
            }
            now
        }

    private suspend fun read(attemptId: Int): AttemptStatus? {
        val status = calls.inspect(attemptId)
        status.attempt?.let { recorder.observe(attemptId, it, status.device.runningVersion) }
        return status.attempt
    }
}

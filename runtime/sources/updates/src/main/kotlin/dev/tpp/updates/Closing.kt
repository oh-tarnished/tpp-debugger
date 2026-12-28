package dev.tpp.updates

import dev.tpp.updates.core.AttemptOutcome
import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState

/** How an attempt's record is closed, from what the device says or from what a call left behind. */
internal class Closing(
    private val recorder: Recorder,
) {
    /** Closes the record from what the device says: its end state, or null for a wait that ran out. */
    suspend fun finish(
        attemptId: Int,
        now: AttemptStatus?,
    ) {
        if (now != null) recorder.update(attemptId) { it.copy(state = now.state, offset = now.offset) }
        endedAs(attemptId, now?.state, now?.reason ?: UpdateReason.UNSPECIFIED)
    }

    /**
     * Closes the record of an attempt that the device holds in [state] with [reason]: an end state gives its outcome,
     * anything else (null: the wait ran out) is UNREACHABLE.
     */
    suspend fun endedAs(
        attemptId: Int,
        state: UpdateState?,
        reason: UpdateReason,
    ) {
        val outcome =
            when (state) {
                UpdateState.CONFIRMED -> AttemptOutcome.CONFIRMED
                UpdateState.ROLLED_BACK -> AttemptOutcome.ROLLED_BACK
                UpdateState.FAILED -> failedAs(reason)
                else -> AttemptOutcome.UNREACHABLE
            }
        close(attemptId, outcome, reason)
    }

    /** Ends the run with the attempt in [now] and no outcome: the caller takes over. */
    suspend fun stopAt(
        attemptId: Int,
        now: AttemptStatus,
    ) {
        recorder.update(attemptId) { it.copy(state = now.state, offset = now.offset) }
    }

    /** Closes the record with [outcome] and [reason], at the time now. */
    suspend fun close(
        attemptId: Int,
        outcome: AttemptOutcome,
        reason: UpdateReason,
    ) {
        recorder.update(attemptId) { it.ended(outcome, reason) }
        recorder.time(attemptId, "ended")
    }

    /**
     * The record after ConfirmUpdate, RevertUpdate or CancelUpdate has left the attempt in [state]; returns [state].
     */
    suspend fun settled(
        attemptId: Int,
        state: UpdateState,
        reason: UpdateReason,
    ): UpdateState {
        recorder.update(attemptId) { it.copy(state = state) }
        val outcome =
            when (state) {
                UpdateState.CONFIRMED -> AttemptOutcome.CONFIRMED
                UpdateState.ROLLED_BACK -> AttemptOutcome.ROLLED_BACK
                UpdateState.FAILED -> failedAs(reason)
                else -> null
            }
        if (outcome != null) close(attemptId, outcome, reasonOf(outcome, reason))
        return state
    }
}

private fun reasonOf(
    outcome: AttemptOutcome,
    reason: UpdateReason,
): UpdateReason = if (outcome == AttemptOutcome.CONFIRMED) UpdateReason.UNSPECIFIED else reason

private fun failedAs(reason: UpdateReason): AttemptOutcome =
    if (reason == UpdateReason.CANCELLED) AttemptOutcome.CANCELLED else AttemptOutcome.FAILED

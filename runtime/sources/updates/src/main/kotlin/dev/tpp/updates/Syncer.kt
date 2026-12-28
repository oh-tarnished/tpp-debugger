package dev.tpp.updates

import dev.tpp.updates.core.AttemptOutcome
import dev.tpp.updates.core.AttemptPhase
import dev.tpp.updates.core.AttemptRecord
import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.Capabilities
import dev.tpp.updates.core.Reconcile
import dev.tpp.updates.core.ReconcileAction
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState

private const val REPLAY = 8

/** What an updater that connects does (tracking.md sections 4 and 5): the two reads, then the row of the table. */
internal class Syncer(
    private val calls: Calls,
    private val recorder: Recorder,
    private val course: Course,
) {
    /**
     * Takes the [open] records of the application, reads the device, and acts on the table; returns the records held.
     */
    suspend fun sync(open: List<AttemptRecord>): List<AttemptRecord> {
        open.forEach { recorder.put(it) }
        val record = recorder.all().lastOrNull { it.phase != AttemptPhase.ENDED }
        val status = calls.inspect(0)
        val latest = status.attempt
        val mine = record?.let { mineOf(it, latest) }
        val action = Reconcile.action(record, mine, latest, recorder.all().map { it.attemptId }.toSet())
        act(action, record, mine, latest, status.device.capabilities)
        return recorder.all()
    }

    private suspend fun mineOf(
        record: AttemptRecord,
        latest: AttemptStatus?,
    ): AttemptStatus? =
        latest?.takeIf { it.attemptId == record.attemptId }
            ?: calls.history(REPLAY).firstOrNull { it.attemptId == record.attemptId }

    private suspend fun act(
        action: ReconcileAction,
        record: AttemptRecord?,
        mine: AttemptStatus?,
        latest: AttemptStatus?,
        capabilities: Int,
    ) {
        val id = record?.attemptId ?: 0
        when (action) {
            ReconcileAction.NOTHING, ReconcileAction.WAIT -> {
                return
            }

            ReconcileAction.RECORD_UNKNOWN_ORIGIN -> {
                latest?.let { unknownOrigin(it) }
            }

            ReconcileAction.RESUME -> {
                recorder.update(id) { it.copy(state = mine?.state ?: it.state, offset = mine?.offset ?: it.offset) }
            }

            ReconcileAction.CONFIRM -> {
                confirm(id, mine, capabilities)
            }

            ReconcileAction.CLOSE_WITH_DEVICE_END, ReconcileAction.RECORD_ROLLBACK, ReconcileAction.CLOSE_CONFIRMED -> {
                course.closing.finish(id, mine)
            }

            ReconcileAction.MARK_UNKNOWN -> {
                recorder.update(id) { it.ended(AttemptOutcome.UNKNOWN, UpdateReason.UNSPECIFIED) }
                recorder.time(id, "ended")
            }
        }
    }

    private suspend fun confirm(
        id: Int,
        mine: AttemptStatus?,
        capabilities: Int,
    ) {
        recorder.update(id) { it.copy(state = UpdateState.TRIAL, seenVersion = mine?.targetVersion ?: it.seenVersion) }
        if (capabilities and Capabilities.CONFIRM_HOST == 0) return
        calls.settle("ConfirmUpdate", id, setOf(UpdateState.CONFIRMED)) {
            calls.service.confirmUpdate(msg("ConfirmUpdateRequest", "attempt_id" to id))
        }
        course.closing.finish(id, calls.inspect(id).attempt)
    }

    private suspend fun unknownOrigin(latest: AttemptStatus) {
        recorder.update(latest.attemptId) {
            it.copy(
                phase = if (latest.ended) AttemptPhase.ENDED else AttemptPhase.ACTIVE,
                state = latest.state,
                reason = latest.reason,
                previousVersion = latest.previousVersion,
                targetVersion = latest.targetVersion,
                offset = latest.offset,
                size = latest.size,
                outcome = if (latest.ended) AttemptOutcome.UNKNOWN else null,
            )
        }
    }
}

package dev.tpp.updates.core

/** What an updater that connects does about the record of an attempt, after the two reads of tracking.md section 4. */
public enum class ReconcileAction {
    /** Nothing to do. */
    NOTHING,

    /** The device has an attempt that the record does not know: record it as of unknown origin and leave it alone. */
    RECORD_UNKNOWN_ORIGIN,

    /** Continue the transfer at the device's offset. */
    RESUME,

    /** The device's state is not yet the next one of the course (verifying, switching): read again. */
    WAIT,

    /** The trial runs the offered version: call ConfirmUpdate when the mode needs the host. */
    CONFIRM,

    /** The device ended the attempt as FAILED or CANCELLED: close the record with that outcome and reason. */
    CLOSE_WITH_DEVICE_END,

    /** The device rolled the attempt back: record it and the reason; the policy decides about another offer. */
    RECORD_ROLLBACK,

    /** The device confirmed: close the record as confirmed. */
    CLOSE_CONFIRMED,

    /**
     * The device cannot account for the attempt (the history lost it, or a state that is not possible): outcome
     * unknown.
     */
    MARK_UNKNOWN,
}

/** Tracking.md section 4 as a pure function: the open record, what the device says of that attempt, and the table. */
public object Reconcile {
    /**
     * The action for the [open] record of an attempt (null when the updater has none) given what the device [mine]
     * says of that attempt
     * (null when the journal and the history do not have it), and [latest], the device's latest attempt, with the ids
     * [known] that the
     * updater has recorded already.
     */
    public fun action(
        open: AttemptRecord?,
        mine: AttemptStatus?,
        latest: AttemptStatus?,
        known: Set<Int>,
    ): ReconcileAction =
        when {
            open == null -> unknownOrigin(latest, known)
            mine == null || mine.state == UpdateState.IDLE -> ReconcileAction.MARK_UNKNOWN
            else -> forOpen(open.state, mine.state)
        }

    private fun unknownOrigin(
        latest: AttemptStatus?,
        known: Set<Int>,
    ): ReconcileAction =
        if (latest == null || latest.state == UpdateState.IDLE || latest.attemptId in known) {
            ReconcileAction.NOTHING
        } else {
            ReconcileAction.RECORD_UNKNOWN_ORIGIN
        }

    private fun forOpen(
        recorded: UpdateState,
        device: UpdateState,
    ): ReconcileAction =
        when (device) {
            UpdateState.CONFIRMED -> ReconcileAction.CLOSE_CONFIRMED
            UpdateState.ROLLED_BACK -> ReconcileAction.RECORD_ROLLBACK
            UpdateState.FAILED -> ReconcileAction.CLOSE_WITH_DEVICE_END
            UpdateState.TRIAL -> ReconcileAction.CONFIRM
            UpdateState.OFFERED, UpdateState.DOWNLOADING -> offeredOrDownloading(recorded)
            UpdateState.VERIFYING, UpdateState.READY, UpdateState.SWITCHING -> ahead(recorded, device)
            else -> ReconcileAction.MARK_UNKNOWN
        }

    // a record that says SWITCHING or TRIAL, and a device that is back at the old version with nothing recorded, is
    // not possible
    private fun offeredOrDownloading(recorded: UpdateState): ReconcileAction =
        if (recorded == UpdateState.SWITCHING || recorded == UpdateState.TRIAL) {
            ReconcileAction.MARK_UNKNOWN
        } else {
            ReconcileAction.RESUME
        }

    private fun ahead(
        recorded: UpdateState,
        device: UpdateState,
    ): ReconcileAction {
        val lost = recorded == UpdateState.SWITCHING && device != UpdateState.SWITCHING
        return if (lost) ReconcileAction.MARK_UNKNOWN else ReconcileAction.WAIT
    }
}

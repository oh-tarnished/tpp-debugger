package dev.tpp.updates.core

/** How an attempt ended at the updater (tracking.md section 2). */
public enum class AttemptOutcome {
    /** The new image is confirmed. */
    CONFIRMED,

    /** The old image runs again; the reason says why. */
    ROLLED_BACK,

    /** The attempt failed before the switch, or the offer was refused; the reason says why. */
    FAILED,

    /** The updater cancelled it. */
    CANCELLED,

    /** Three segments gained no byte. */
    STALLED,

    /** The device did not come back within the limits. */
    UNREACHABLE,

    /** The session has no streaming, or the device has no table of updates. */
    UNSUPPORTED,

    /** The device's history no longer has the attempt, so its end is not known. */
    UNKNOWN,
}

/**
 * Where an attempt is at the updater; PLANNED and WAITING are the updater's own and are never sent (tracking.md
 * section 2).
 */
public enum class AttemptPhase {
    /** A decision to offer; no offer yet. */
    PLANNED,

    /** Offered and moving. */
    ACTIVE,

    /** Offered, the session was lost, and the updater waits for the device to return. */
    WAITING,

    /** Ended: [AttemptRecord.outcome] says how. */
    ENDED,
}

/**
 * One Link status that a call got, for the record.
 *
 * @property call the name of the call
 * @property status the name of the status
 * @property atMs the updater's clock
 */
public data class LinkError(
    public val call: String,
    public val status: String,
    public val atMs: Long,
)

/**
 * The updater's record of one attempt on one device (tracking.md section 2). It is a value: every change is a new
 * record given to the sink.
 *
 * @property deviceId the application's name for the device, from the options
 * @property attemptId the attempt, chosen once by the updater
 * @property releaseId the release of the updater's catalog, or empty
 * @property phase where the attempt is at the updater
 * @property state the latest state read from the device or from an event
 * @property reason the reason of a refusal or an end
 * @property outcome how it ended, null while it has not
 * @property previousVersion the version that ran when it began
 * @property targetVersion the offered version
 * @property seenVersion the version that the device reported at the latest read
 * @property offset the device's offset at the latest read
 * @property size the image size
 * @property bytesSent bytes of items sent
 * @property segments UploadImage calls opened
 * @property resends bytes sent that the device already had
 * @property decision the rollout decision behind the offer, when there is one
 * @property times the updater's clock in UTC milliseconds by name: planned, offered, first_byte, last_byte, verified,
 * applied,
 *   trial_seen, ended, last_event
 * @property linkErrors the last 8 Link statuses with their calls
 */
public data class AttemptRecord(
    public val deviceId: String,
    public val attemptId: Int,
    public val releaseId: String = "",
    public val phase: AttemptPhase = AttemptPhase.PLANNED,
    public val state: UpdateState = UpdateState.UNSPECIFIED,
    public val reason: UpdateReason = UpdateReason.UNSPECIFIED,
    public val outcome: AttemptOutcome? = null,
    public val previousVersion: Version = Version.ZERO,
    public val targetVersion: Version = Version.ZERO,
    public val seenVersion: Version = Version.ZERO,
    public val offset: Long = 0,
    public val size: Long = 0,
    public val bytesSent: Long = 0,
    public val segments: Int = 0,
    public val resends: Long = 0,
    public val decision: RolloutDecision? = null,
    public val times: Map<String, Long> = emptyMap(),
    public val linkErrors: List<LinkError> = emptyList(),
)

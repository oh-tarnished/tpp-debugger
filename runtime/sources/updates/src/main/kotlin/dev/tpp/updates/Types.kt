package dev.tpp.updates

import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.Decision
import dev.tpp.updates.core.DeviceInfo
import dev.tpp.updates.core.ImageSource
import dev.tpp.updates.core.SignedManifest
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import dev.tpp.updates.core.Version
import kotlin.time.Duration

/**
 * What InspectUpdateStatus says.
 *
 * @property device the facts of the device
 * @property attempt the attempt asked for (the latest when none was named); null when the history is empty or has no
 * such attempt
 */
public data class DeviceStatus(
    public val device: DeviceInfo,
    public val attempt: AttemptStatus?,
)

/**
 * A release to put on a device: the signed manifest and the image it describes.
 *
 * @property manifest the 108 bytes as signed, the key id and the signature
 * @property image the bytes of the image, which the host checks against the manifest before it offers
 * @property releaseId the name in the updater's catalog, for the record
 */
public class UpdateRelease(
    public val manifest: SignedManifest,
    public val image: ImageSource,
    public val releaseId: String = "",
)

/**
 * The answer to an offer (service.md section 4: a refusal is an answer, not an exception).
 *
 * @property attemptId the attempt this is about
 * @property decision ACCEPTED, ALREADY_ACCEPTED or REFUSED
 * @property reason UNSPECIFIED unless REFUSED
 * @property state the state of the attempt after the call
 * @property offset where the transfer continues
 * @property chunkSize the chunk the host uses until the attempt ends; 0 when refused
 * @property currentAttemptId the attempt that blocks the offer, when the reason is ATTEMPT_ACTIVE
 * @property retryDelay a hint for BUSY and BATTERY_LOW; zero means unknown
 * @property refusedByHost true when the host's own checks refused and the device was not asked
 */
public data class OfferResult(
    public val attemptId: Int,
    public val decision: Decision,
    public val reason: UpdateReason = UpdateReason.UNSPECIFIED,
    public val state: UpdateState = UpdateState.UNSPECIFIED,
    public val offset: Long = 0,
    public val chunkSize: Int = 0,
    public val currentAttemptId: Int = 0,
    public val retryDelay: Duration = Duration.ZERO,
    public val refusedByHost: Boolean = false,
) {
    /** True for ACCEPTED and ALREADY_ACCEPTED. */
    public val accepted: Boolean get() = decision == Decision.ACCEPTED || decision == Decision.ALREADY_ACCEPTED
}

/**
 * The answer to an apply.
 *
 * @property decision ACCEPTED, ALREADY_ACCEPTED or REFUSED
 * @property reason UNSPECIFIED unless REFUSED or the attempt ended
 * @property state SWITCHING when taken
 */
public data class ApplyResult(
    public val decision: Decision,
    public val reason: UpdateReason,
    public val state: UpdateState,
)

/**
 * How an upload ended: the transfer is a loop of segments (transfer.md section 1) and this is where the loop stopped.
 */
public sealed interface UploadOutcome {
    /**
     * Every byte is on the device; it verifies, or has.
     *
     * @property state VERIFYING or READY
     * @property storedOffset the size of the image
     */
    public data class Complete(
        public val state: UpdateState,
        public val storedOffset: Long,
    ) : UploadOutcome

    /**
     * The attempt ended on the device before the last byte.
     *
     * @property state FAILED, ROLLED_BACK or CONFIRMED
     * @property reason why
     */
    public data class Ended(
        public val state: UpdateState,
        public val reason: UpdateReason,
    ) : UploadOutcome

    /**
     * Three segments in a row gained no byte (tracking.md section 2: stalled).
     *
     * @property offset the device's offset
     */
    public data class Stalled(
        public val offset: Long,
    ) : UploadOutcome

    /** The session has no streaming, so UploadImage cannot be called (tracking.md section 2: unsupported). */
    public data object Unsupported : UploadOutcome
}

/**
 * The latest progress of an attempt.
 *
 * @property attemptId the attempt
 * @property state the state
 * @property offset bytes on the device
 * @property size the image size
 */
public data class UploadProgress(
    public val attemptId: Int,
    public val state: UpdateState,
    public val offset: Long,
    public val size: Long,
)

/**
 * Something that happened, for a screen or a log. A lost event costs nothing: the status of the device is the truth.
 */
public sealed interface UpdateEvent {
    /**
     * PublishUpdateProgress of the device, or the host's own read.
     *
     * @property progress the progress
     */
    public data class Progress(
        public val progress: UploadProgress,
    ) : UpdateEvent

    /**
     * PublishUpdateEvent of the device (acknowledged).
     *
     * @property attemptId the attempt
     * @property state READY, SWITCHING, TRIAL, CONFIRMED, ROLLED_BACK or FAILED
     * @property reason the reason, when there is one
     * @property runningVersion the version that ran when the device made the event
     */
    public data class State(
        public val attemptId: Int,
        public val state: UpdateState,
        public val reason: UpdateReason,
        public val runningVersion: Version,
    ) : UpdateEvent

    /**
     * One UploadImage call ended.
     *
     * @property attemptId the attempt
     * @property number the segment, from 1
     * @property from the offset it started at
     * @property storedOffset the offset the device reported afterwards, or -1 when the call failed
     * @property result what ended it: "reply", or the name of the status
     */
    public data class Segment(
        public val attemptId: Int,
        public val number: Int,
        public val from: Long,
        public val storedOffset: Long,
        public val result: String,
    ) : UpdateEvent

    /**
     * The record sink threw; the update goes on.
     *
     * @property attemptId the attempt
     * @property cause what it threw
     */
    public data class SinkFailed(
        public val attemptId: Int,
        public val cause: Throwable,
    ) : UpdateEvent
}

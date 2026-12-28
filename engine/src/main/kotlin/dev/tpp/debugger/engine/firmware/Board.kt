package dev.tpp.debugger.engine.firmware

import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.Capabilities
import dev.tpp.updates.core.DeviceInfo
import dev.tpp.updates.core.UpdateState

private const val SHORT_DIGEST = 8

/** Where an update is, as the board says it. */
enum class Stage {
    /** The board wants the image, or the rest of it. */
    SENDING,

    /** The board has the whole image and checks it. */
    CHECKING,

    /** The image is good and waits. The old version still runs. */
    READY,

    /** The board starts the new version. */
    RESTARTING,

    /** The new version runs and is not kept yet: a restart brings the old one back. */
    TRIAL,

    /** The new version is there to stay. */
    KEPT,

    /** The old version runs again. */
    WENT_BACK,

    /** It ended before the new version ran. */
    FAILED,

    /** The board says something that this app does not know. */
    UNKNOWN,
    ;

    /** Whether the update is over. */
    val ended: Boolean get() = this == KEPT || this == WENT_BACK || this == FAILED

    /** Whether the board does something by itself now. */
    val moves: Boolean get() = this == CHECKING || this == RESTARTING || this == TRIAL
}

/**
 * One update of a board, as the board remembers it.
 *
 * @property id the number that the phone gave it
 * @property stage where it is
 * @property from the version that ran before
 * @property to the version of the image
 * @property offset the bytes that the board has
 * @property size the size of the image in bytes
 * @property fingerprint the first digits of the SHA-256 of the image
 * @property reason why it failed or went back, in one sentence, or null
 */
data class Attempt(
    val id: Int,
    val stage: Stage,
    val from: String,
    val to: String,
    val offset: Long,
    val size: Long,
    val fingerprint: String,
    val reason: String? = null,
)

/**
 * What a board says of itself.
 *
 * @property version the version that runs
 * @property kept whether that version is there to stay
 * @property room the largest image that it can hold, in bytes
 * @property asksPhone whether the phone may say that a new version stays; otherwise the board decides alone
 */
data class Board(
    val version: String,
    val kept: Boolean,
    val room: Long,
    val asksPhone: Boolean,
)

internal fun boardOf(info: DeviceInfo): Board =
    Board(info.runningVersion.toString(), info.runningConfirmed, info.slotCapacity, info.capabilities and Capabilities.CONFIRM_HOST != 0)

internal fun attemptOf(status: AttemptStatus): Attempt =
    Attempt(
        id = status.attemptId,
        stage = stageOf(status.state),
        from = status.previousVersion.toString(),
        to = status.targetVersion.toString(),
        offset = status.offset,
        size = status.size,
        fingerprint = fingerprintOf(status.imageDigest),
        reason = wordsOf(status.reason),
    )

/** Enough of a SHA-256 to tell two images from each other. The board compares the whole of it. */
internal fun fingerprintOf(digest: ByteArray): String = digest.copyOf(minOf(digest.size, SHORT_DIGEST)).toHexString()

private fun stageOf(state: UpdateState): Stage =
    when (state) {
        UpdateState.OFFERED, UpdateState.DOWNLOADING -> Stage.SENDING
        UpdateState.VERIFYING -> Stage.CHECKING
        UpdateState.READY -> Stage.READY
        UpdateState.SWITCHING -> Stage.RESTARTING
        UpdateState.TRIAL -> Stage.TRIAL
        UpdateState.CONFIRMED -> Stage.KEPT
        UpdateState.ROLLED_BACK -> Stage.WENT_BACK
        UpdateState.FAILED -> Stage.FAILED
        UpdateState.UNSPECIFIED, UpdateState.IDLE, UpdateState.UNRECOGNISED -> Stage.UNKNOWN
    }

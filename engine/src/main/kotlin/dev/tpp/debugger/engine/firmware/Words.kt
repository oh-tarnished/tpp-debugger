package dev.tpp.debugger.engine.firmware

import dev.tpp.link.CallFailed
import dev.tpp.link.LinkException
import dev.tpp.updates.DeviceCannotUpdate
import dev.tpp.updates.DeviceUnreachable
import dev.tpp.updates.UpdateCallFailed
import dev.tpp.updates.core.AttemptOutcome
import dev.tpp.updates.core.AttemptRecord
import dev.tpp.updates.core.UpdateReason

/** [reason] in one plain sentence, or null when there is none. */
@Suppress("CyclomaticComplexMethod") // one line for each reason
internal fun wordsOf(reason: UpdateReason): String? =
    when (reason) {
        UpdateReason.UNSPECIFIED -> null
        UpdateReason.BUSY -> "The board is busy. Try again later."
        UpdateReason.BATTERY_LOW -> "The battery of the board is too low."
        UpdateReason.ATTEMPT_ACTIVE -> "Another update of this board has not ended."
        UpdateReason.TRIAL_PENDING -> "The version that runs is not kept yet."
        UpdateReason.TOO_MANY_FAILURES -> "Too many updates failed. Restart the board first."
        UpdateReason.BAD_MANIFEST -> "The board cannot read the manifest."
        UpdateReason.BAD_SIGNATURE -> "The signature is wrong. The board takes only what its maker signed."
        UpdateReason.UNKNOWN_KEY -> "The board does not know the key that signed the manifest."
        UpdateReason.WRONG_PRODUCT -> "The image is for another product."
        UpdateReason.WRONG_HARDWARE -> "The image is not for this revision of the board."
        UpdateReason.WRONG_AUDIENCE -> "The image is for one other board only."
        UpdateReason.UNSUPPORTED_TARGET -> "The image is for a part that the board cannot update."
        UpdateReason.TOO_LARGE -> "The image is too large for the board."
        UpdateReason.DOWNGRADE -> "The image is older than what runs now."
        UpdateReason.SECURITY_VERSION_LOW -> "The image is older than the last security fix that the board has."
        UpdateReason.MIN_VERSION -> "The board needs a version in between first."
        UpdateReason.UNSUPPORTED_ALG -> "The board cannot check this kind of signature."
        UpdateReason.UNSUPPORTED_PLATFORM -> "The board cannot try a new version and go back."
        UpdateReason.SAME_IMAGE -> "The board already runs this image."
        UpdateReason.CANCELLED -> "It was cancelled."
        UpdateReason.DIGEST_MISMATCH -> "What the board wrote is not what was sent."
        UpdateReason.SIGNATURE_RECHECK -> "The signature was wrong when the board looked again."
        UpdateReason.SLOT_ERROR -> "The board could not write or read its flash."
        UpdateReason.PLATFORM_REJECTED -> "The bootloader does not take this image."
        UpdateReason.STORE_ERROR -> "The board could not keep its notes about the update."
        UpdateReason.BOOT_ERROR -> "The board could not tell its bootloader to change."
        UpdateReason.TRIAL_RESET -> "The new version restarted before it was kept."
        UpdateReason.HEALTH_FAILED -> "The new version found that it does not work."
        UpdateReason.CONFIRM_TIMEOUT -> "Nobody kept the new version in time."
        UpdateReason.HOST_ROLLBACK -> "The phone asked for the old version again."
        UpdateReason.NOT_SWITCHED -> "The new version never started."
        UpdateReason.VERSION_MISMATCH -> "Another version started than the one that was sent."
        UpdateReason.UNRECOGNISED -> "The board gives a reason that this app does not know."
    }

/** What a person reads when an update ended as [record] says, or null when it did not end. */
internal fun wordsOf(record: AttemptRecord): String? =
    when (record.outcome) {
        null, AttemptOutcome.CONFIRMED -> null
        AttemptOutcome.STALLED -> "The board takes no more bytes. What it has stays there: send again to go on."
        AttemptOutcome.UNSUPPORTED -> "This link has no streams, so an image cannot be sent."
        AttemptOutcome.UNREACHABLE -> LOST
        else -> wordsOf(record.reason) ?: "The update ended, and the board gives no reason."
    }

/** What a person reads when a step ended with [failure]. */
internal fun wordsOf(failure: Exception): String =
    when (failure) {
        is Stopped -> failure.message.orEmpty()
        is DeviceUnreachable -> LOST
        is DeviceCannotUpdate -> "This board cannot be updated over Link."
        is UpdateCallFailed -> if (failure.status == "ALREADY_EXISTS") OTHER_MANIFEST else "The board refused ${failure.call}: ${plain(failure.status)}."
        is CallFailed -> "The board did not answer: ${plain(failure.status.name)}."
        is LinkException -> "The connection ended."
        else -> "The board sent something that this app cannot read."
    }

private fun plain(status: String): String = status.lowercase().replace('_', ' ')

private const val LOST = "The board did not come back in time. What it has stays there: look again when it is connected."
private const val OTHER_MANIFEST = "The board has this image already, with another manifest. Cancel that update first."

/** A step that cannot go on; the message says why. */
internal class Stopped(
    message: String,
) : Exception(message)

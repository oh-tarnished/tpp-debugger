package dev.tpp.updates

import com.google.protobuf.DynamicMessage
import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.DeviceInfo
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import dev.tpp.updates.core.Version

/** The version in [this] message; 0.0.0.0 when it is absent. */
internal fun DynamicMessage?.toVersion(): Version =
    if (this == null) Version.ZERO else Version(int("major"), int("minor"), int("revision"), long("build"))

/** The facts of a DeviceInfo message. */
internal fun DynamicMessage.toDeviceInfo(): DeviceInfo =
    DeviceInfo(
        productId = bytes("product_id"),
        hwRev = int("hw_rev"),
        runningVersion = sub("running_version").toVersion(),
        securityFloor = long("security_floor"),
        runningConfirmed = bool("running_confirmed"),
        capabilities = int("capabilities"),
        maxChunk = int("max_chunk"),
        slotCapacity = long("slot_capacity"),
        eraseSize = long("erase_size"),
    )

/** The state of an AttemptStatus message. */
internal fun DynamicMessage.toAttempt(): AttemptStatus =
    AttemptStatus(
        attemptId = int("attempt_id"),
        state = UpdateState.of(number("state")),
        reason = UpdateReason.of(number("reason")),
        offset = long("offset"),
        size = long("size"),
        previousVersion = sub("previous_version").toVersion(),
        targetVersion = sub("target_version").toVersion(),
        imageDigest = bytes("image_digest"),
        securityVersion = long("security_version"),
        resetReason = int("reset_reason"),
    )

/** [this] as a DeviceInfo message, for a device that answers (tests). */
internal fun DeviceInfo.toMessage(): DynamicMessage =
    msg(
        "DeviceInfo",
        "product_id" to productId,
        "hw_rev" to hwRev,
        "running_version" to runningVersion,
        "security_floor" to securityFloor,
        "running_confirmed" to runningConfirmed,
        "capabilities" to capabilities,
        "max_chunk" to maxChunk,
        "slot_capacity" to slotCapacity,
        "erase_size" to eraseSize,
    )

/** [this] as an AttemptStatus message, for a device that answers (tests). */
internal fun AttemptStatus.toMessage(): DynamicMessage =
    msg(
        "AttemptStatus",
        "attempt_id" to attemptId,
        "state" to state,
        "reason" to reason,
        "offset" to offset,
        "size" to size,
        "previous_version" to previousVersion,
        "target_version" to targetVersion,
        "image_digest" to imageDigest,
        "security_version" to securityVersion,
        "reset_reason" to resetReason,
    )

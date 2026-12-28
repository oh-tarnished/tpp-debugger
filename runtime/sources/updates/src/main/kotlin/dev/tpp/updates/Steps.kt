package dev.tpp.updates

import dev.tpp.link.core.LinkStatus
import dev.tpp.updates.core.Decision
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import kotlin.time.Duration

private val SWITCHED = setOf(UpdateState.SWITCHING, UpdateState.TRIAL, UpdateState.CONFIRMED)

/**
 * ApplyUpdate (service.md section 5). The device replies and then restarts, so a lost reply or a lost session means
 * "maybe switched": the
 * host waits for the session, reads the status, and repeats the call only when the attempt is still READY.
 */
internal suspend fun Calls.apply(
    attemptId: Int,
    rebootDelay: Duration,
): ApplyResult {
    var result: ApplyResult? = null
    var tries = 0
    while (result == null) {
        val reply =
            runCatching {
                repeating(attemptId, "ApplyUpdate") {
                    val request = msg("ApplyUpdateRequest", "attempt_id" to attemptId, "reboot_delay" to rebootDelay)
                    service.applyUpdate(request)
                }
            }.getOrElse { if (it is DeviceUnreachable) null else throw it }
        result =
            if (reply != null) {
                ApplyResult(
                    Decision.of(reply.number("decision")),
                    UpdateReason.of(reply.number("reason")),
                    UpdateState.of(reply.number("state")),
                )
            } else {
                afterLostApply(attemptId, ++tries > options.timings.repeats)
            }
    }
    return result
}

private suspend fun Calls.afterLostApply(
    attemptId: Int,
    giveUp: Boolean,
): ApplyResult? {
    val now = inspect(attemptId).attempt
    return when {
        now != null && now.state in SWITCHED -> {
            ApplyResult(Decision.ALREADY_ACCEPTED, UpdateReason.UNSPECIFIED, now.state)
        }

        now != null && now.state == UpdateState.READY && !giveUp -> {
            null
        }

        now != null && now.state == UpdateState.READY -> {
            throw DeviceUnreachable("ApplyUpdate: no answer, and the attempt is READY")
        }

        else -> {
            ApplyResult(Decision.REFUSED, now?.reason ?: UpdateReason.UNSPECIFIED, now?.state ?: UpdateState.IDLE)
        }
    }
}

/**
 * ConfirmUpdate, RevertUpdate or CancelUpdate: the state the device reports. FAILED_PRECONDITION is read through the
 * status: it is fine when
 * the attempt is already in a state in [fine] (a repeat after a lost reply), and a failure otherwise.
 */
internal suspend fun Calls.settle(
    call: String,
    attemptId: Int,
    fine: Set<UpdateState>,
    send: suspend () -> com.google.protobuf.DynamicMessage,
): UpdateState =
    try {
        UpdateState.of(repeating(attemptId, call) { send() }.number("state"))
    } catch (e: UpdateCallFailed) {
        val now = if (e.status == LinkStatus.FAILED_PRECONDITION.name) inspect(attemptId).attempt?.state else null
        if (now != null && now in fine) now else throw e
    }

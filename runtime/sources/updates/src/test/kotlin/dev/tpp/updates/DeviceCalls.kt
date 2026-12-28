package dev.tpp.updates

import com.google.protobuf.DynamicMessage
import dev.tpp.link.CallFailed
import dev.tpp.link.LinkException
import dev.tpp.link.core.LinkStatus
import dev.tpp.updates.core.Decision
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import dev.tpp.updates.core.digest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

internal const val SLOT = 65536L

private val EARLY = setOf(UpdateState.OFFERED, UpdateState.DOWNLOADING, UpdateState.VERIFYING, UpdateState.READY)

/** UploadImage as the device does it: every item is the key of service.md section 5 (attempt, offset). */
internal suspend fun ScriptedDevice.upload(items: Flow<DynamicMessage>): DynamicMessage {
    var att: Att? = null
    items.collect { item ->
        val current = find(item.int("attempt_id")) ?: throw CallFailed(LinkStatus.NOT_FOUND)
        att = current
        accept(current, item)
        delay(behavior.chunkDelayMs)
    }
    val done = att ?: throw CallFailed(LinkStatus.INVALID_ARGUMENT)
    return msg(
        "UploadImageResponse",
        "attempt_id" to done.id,
        "stored_offset" to done.offset,
        "state" to done.state,
        "reason" to done.reason,
    )
}

private suspend fun ScriptedDevice.accept(
    current: Att,
    item: DynamicMessage,
) {
    val open = current.state == UpdateState.OFFERED || current.state == UpdateState.DOWNLOADING
    val status = if (current.ended) LinkStatus.ABORTED else LinkStatus.FAILED_PRECONDITION
    if (!open) throw CallFailed(status)
    current.state = UpdateState.DOWNLOADING
    write(current, item.long("offset"), item.bytes("data"))
}

private suspend fun ScriptedDevice.write(
    att: Att,
    offset: Long,
    data: ByteArray,
) {
    if (behavior.stall) return
    when {
        offset > att.offset -> {
            throw CallFailed(LinkStatus.OUT_OF_RANGE)
        }

        offset + data.size <= att.offset -> {
            behavior.dropped++
        }

        else -> {
            val from = (att.offset - offset).toInt()
            att.buffer.write(data, from, data.size - from)
            att.offset += data.size - from
            behavior.written++
        }
    }
    if (att.offset == att.manifest.imageSize && att.state == UpdateState.DOWNLOADING) verify(att)
}

private suspend fun ScriptedDevice.verify(att: Att) {
    val ok = testCrypto().digest(att.buffer.toByteArray()).contentEquals(att.manifest.imageDigest)
    att.state = if (ok) UpdateState.READY else UpdateState.FAILED
    if (!ok) att.reason = UpdateReason.DIGEST_MISMATCH
    publish(att)
}

/** ApplyUpdate: marks the slot, answers, and restarts into the trial after the time of the behavior. */
internal fun ScriptedDevice.apply(request: DynamicMessage): DynamicMessage {
    val att = find(request.int("attempt_id")) ?: throw CallFailed(LinkStatus.NOT_FOUND)
    val repeat = att.state in setOf(UpdateState.SWITCHING, UpdateState.TRIAL, UpdateState.CONFIRMED)
    if (!repeat && att.state != UpdateState.READY) throw CallFailed(LinkStatus.FAILED_PRECONDITION)
    if (!repeat) {
        att.state = UpdateState.SWITCHING
        restart(att)
    }
    val decision = if (repeat) Decision.ALREADY_ACCEPTED else Decision.ACCEPTED
    return msg("ApplyUpdateResponse", "decision" to decision, "state" to att.state)
}

private fun ScriptedDevice.restart(att: Att) {
    scope.launch {
        delay(behavior.restartMs)
        cut()
        delay(behavior.restartMs)
        if (behavior.trial == Trial.ROLLS_BACK) {
            end(att, UpdateState.ROLLED_BACK, UpdateReason.TRIAL_RESET)
        } else {
            running = att.manifest.version
            confirmed = false
            att.state = UpdateState.TRIAL
        }
        publish(att)
        if (behavior.reconnects) raise()
        delay(behavior.restartMs)
        if (behavior.trial == Trial.SELF_CONFIRMS && att.state == UpdateState.TRIAL) {
            end(att, UpdateState.CONFIRMED, UpdateReason.UNSPECIFIED)
            publish(att)
        }
    }
}

private fun ScriptedDevice.end(
    att: Att,
    state: UpdateState,
    reason: UpdateReason,
) {
    att.state = state
    att.reason = reason
    if (state == UpdateState.CONFIRMED) confirmed = true
    if (state == UpdateState.ROLLED_BACK) running = att.previous
}

/** ConfirmUpdate. */
internal fun ScriptedDevice.confirm(request: DynamicMessage): DynamicMessage {
    val att = find(request.int("attempt_id")) ?: throw CallFailed(LinkStatus.NOT_FOUND)
    val open = att.state == UpdateState.TRIAL || att.state == UpdateState.CONFIRMED
    if (!open) throw CallFailed(LinkStatus.FAILED_PRECONDITION)
    if (att.state == UpdateState.TRIAL && !att.hostOk) {
        att.hostOk = true
        scope.launch {
            delay(behavior.healthMs)
            if (att.state == UpdateState.TRIAL) {
                end(att, UpdateState.CONFIRMED, UpdateReason.UNSPECIFIED)
                publish(att)
            }
        }
    }
    return msg("ConfirmUpdateResponse", "state" to att.state)
}

/** RevertUpdate. */
internal fun ScriptedDevice.revert(request: DynamicMessage): DynamicMessage {
    val att = find(request.int("attempt_id")) ?: throw CallFailed(LinkStatus.NOT_FOUND)
    if (att.state == UpdateState.TRIAL) end(att, UpdateState.ROLLED_BACK, UpdateReason.HOST_ROLLBACK)
    if (att.state != UpdateState.ROLLED_BACK) throw CallFailed(LinkStatus.FAILED_PRECONDITION)
    publish(att)
    return msg("RevertUpdateResponse", "state" to att.state)
}

/** CancelUpdate. */
internal fun ScriptedDevice.cancel(request: DynamicMessage): DynamicMessage {
    val att = find(request.int("attempt_id")) ?: throw CallFailed(LinkStatus.NOT_FOUND)
    if (att.state in EARLY) end(att, UpdateState.FAILED, UpdateReason.CANCELLED)
    if (!att.ended) throw CallFailed(LinkStatus.FAILED_PRECONDITION)
    publish(att)
    return msg("CancelUpdateResponse", "state" to att.state)
}

/**
 * An acknowledged event on the topic, as the device sends it while the session is open; the state is the one of now.
 */
internal fun ScriptedDevice.publish(att: Att) {
    val event =
        msg(
            "PublishUpdateEventRequest",
            "attempt_id" to att.id,
            "state" to att.state,
            "reason" to att.reason,
            "running_version" to running,
        )
    scope.launch {
        try {
            service.publishUpdateEvent(event)
        } catch (ignored: LinkException) {
            behavior.arrived.merge("EventLost", 1, Int::plus)
        }
    }
}

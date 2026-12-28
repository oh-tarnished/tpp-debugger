package dev.tpp.updates

import com.google.protobuf.DynamicMessage
import dev.tpp.link.CallFailed
import dev.tpp.link.LinkException
import dev.tpp.link.core.LinkStatus
import dev.tpp.updates.adapters.jca.JcaCrypto
import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.Capabilities
import dev.tpp.updates.core.Decision
import dev.tpp.updates.core.DeviceFacts
import dev.tpp.updates.core.DeviceInfo
import dev.tpp.updates.core.Manifest
import dev.tpp.updates.core.ManifestChecks
import dev.tpp.updates.core.Precheck
import dev.tpp.updates.core.SignedManifest
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import dev.tpp.updates.core.Version
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_CHUNK = 192
private const val ZERO_ID = 16

/**
 * A device of the updates service for tests, in Kotlin: the states of states.md as far as the host sees them, the
 * checks of
 * manifest.md section 3 through [ManifestChecks.device], the repeats of service.md section 5. It writes into memory.
 * [cut] and
 * [raise] are the session of the pair (the restart of the device).
 */
internal class ScriptedDevice(
    internal val scope: CoroutineScope,
    private val crypto: JcaCrypto,
    val behavior: Behavior,
    internal val cut: () -> Unit,
    internal val raise: () -> Unit,
) {
    var running: Version = V1
    var confirmed = true
    val attempts = ArrayList<Att>()
    lateinit var service: Service

    /** The facts that the device tells in InspectUpdateStatus. */
    fun info() =
        DeviceInfo(
            PRODUCT,
            0,
            running,
            1,
            confirmed,
            Capabilities.RESUME or Capabilities.TRIAL_BOOT or Capabilities.SIG_ED25519 or
                (if (behavior.hostConfirm) Capabilities.CONFIRM_HOST else Capabilities.CONFIRM_SELF),
            behavior.maxChunk,
            SLOT,
            4096,
        )

    private fun facts() =
        DeviceFacts(
            PRODUCT,
            0,
            ByteArray(ZERO_ID),
            SLOT,
            running,
            1,
            null,
            null,
            setOf(1),
            true,
            attempts.any { !it.ended },
            confirmed,
            0,
            Precheck.OK,
        )

    /** Starts every handler on [service]. */
    fun serve(service: Service) {
        this.service = service
        service.inspectUpdateStatus.serve { served("Inspect") { inspect(it) } }
        service.offerUpdate.serve { served("Offer") { offer(it) } }
        service.uploadImage.serve { served("Upload") { upload(it) } }
        service.applyUpdate.serve { served("Apply") { apply(it) } }
        service.confirmUpdate.serve { served("Confirm") { confirm(it) } }
        service.revertUpdate.serve { served("Revert") { revert(it) } }
        service.cancelUpdate.serve { served("Cancel") { cancel(it) } }
        service.replayUpdateAttempts.serve { served("Replay") { replay(it) } }
    }

    private suspend fun <T> served(
        name: String,
        block: suspend () -> T,
    ): T {
        behavior.arrived.merge(name, 1, Int::plus)
        val reply = block()
        if (behavior.loseReply.remove(name)) {
            cut()
            scope.launch {
                delay(1.seconds)
                raise()
            }
        }
        return reply
    }

    /** The attempt [id]; 0 is the latest. */
    fun find(id: Int): Att? = if (id == 0) attempts.lastOrNull() else attempts.firstOrNull { it.id == id }

    private fun inspect(request: DynamicMessage): DynamicMessage {
        val id = request.int("attempt_id")
        val att = find(id)
        if (id != 0 && att == null) throw CallFailed(LinkStatus.NOT_FOUND)
        val attempt = att?.status()?.toMessage()
        return msg("InspectUpdateStatusResponse", "device" to info().toMessage(), "attempt" to attempt)
    }

    private fun replay(request: DynamicMessage) =
        kotlinx.coroutines.flow.flow {
            attempts.asReversed().take(request.int("max_count")).forEach {
                emit(
                    msg(
                        "ReplayUpdateAttemptsResponse",
                        "attempt" to it.status().toMessage(),
                    ),
                )
            }
        }

    private fun answer(
        att: Att,
        decision: Decision,
        chunk: Int = 0,
    ) = msg(
        "OfferUpdateResponse",
        "decision" to decision,
        "state" to att.state,
        "offset" to att.offset,
        "chunk_size" to chunk,
    )

    private fun offer(request: DynamicMessage): DynamicMessage {
        val id = request.int("attempt_id")
        val signed = request.sub("manifest") ?: throw CallFailed(LinkStatus.INVALID_ARGUMENT)
        val body = signed.bytes("body")
        val known = find(id)
        return if (known != null) repeated(known, body, request) else fresh(id, signed, request)
    }

    private fun fresh(
        id: Int,
        signed: DynamicMessage,
        request: DynamicMessage,
    ): DynamicMessage {
        val body = signed.bytes("body")
        val manifest = SignedManifest(body, signed.long("key_id"), signed.bytes("signature"))
        val reason = behavior.refuseOffer ?: ManifestChecks.device(manifest, facts(), crypto)
        val att = if (reason == null) Att(id, body, Manifest.decode(body), running) else null
        att?.let { attempts.add(it) }
        return if (att ==
            null
        ) {
            refuse(checkNotNull(reason), attempts.lastOrNull { !it.ended }?.id ?: 0)
        } else {
            answer(att, Decision.ACCEPTED, chunkOf(request))
        }
    }

    private fun repeated(
        att: Att,
        body: ByteArray,
        request: DynamicMessage,
    ): DynamicMessage {
        if (!att.body.contentEquals(body)) throw CallFailed(LinkStatus.ALREADY_EXISTS)
        return answer(att, Decision.ALREADY_ACCEPTED, chunkOf(request))
    }

    private fun chunkOf(request: DynamicMessage): Int {
        val asked = request.int("preferred_chunk")
        return minOf(if (asked == 0) DEFAULT_CHUNK else asked, behavior.maxChunk)
    }

    /** A refusal as the C device words it: the state is the one of the latest attempt, IDLE when there is none. */
    private fun refuse(
        reason: UpdateReason,
        current: Int,
    ) = msg(
        "OfferUpdateResponse",
        "decision" to Decision.REFUSED,
        "reason" to reason,
        "state" to (attempts.lastOrNull()?.state ?: UpdateState.IDLE),
        "current_attempt_id" to current,
    )
}

package dev.tpp.updates

import com.google.protobuf.DynamicMessage
import dev.tpp.link.CallFailed
import dev.tpp.link.Link
import dev.tpp.link.LinkException
import dev.tpp.link.LinkState
import dev.tpp.link.NotOpen
import dev.tpp.link.core.LinkStatus
import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.Decision
import dev.tpp.updates.core.SignedManifest
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

private val MAYBE =
    setOf(LinkStatus.DEADLINE_EXCEEDED, LinkStatus.CANCELLED, LinkStatus.UNAVAILABLE, LinkStatus.RESOURCE_EXHAUSTED)

/**
 * The calls of the service, each repeatable (service.md section 5): after a lost reply or a lost session the host
 * waits for the session,
 * and repeats the call or reads the status first, as that call's row says.
 */
internal class Calls(
    private val link: Link,
    val service: Service,
    val options: UpdatesOptions,
    private val recorder: Recorder,
) {
    /** Waits until the session is open; [DeviceUnreachable] when it does not open within the timeout. */
    suspend fun awaitOpen() {
        try {
            withTimeout(options.timings.reconnectTimeout) { link.state.first { it is LinkState.Open } }
        } catch (e: TimeoutCancellationException) {
            throw DeviceUnreachable("the session did not open within ${options.timings.reconnectTimeout}", e)
        }
    }

    /** Names a failure that a repeat cannot cure. */
    fun failure(
        call: String,
        status: LinkStatus,
    ): Nothing {
        if (status == LinkStatus.UNIMPLEMENTED) throw DeviceCannotUpdate()
        throw UpdateCallFailed(call, status.name)
    }

    /**
     * Runs [block] when the session is open, and again after a lost reply or session, up to the repeats of the
     * options.
     */
    suspend fun <T> repeating(
        attemptId: Int,
        call: String,
        block: suspend () -> T,
    ): T {
        var tries = 0
        while (true) {
            awaitOpen()
            try {
                return block()
            } catch (e: CallFailed) {
                tries = again(attemptId, call, e.status, tries, e)
            } catch (e: NotOpen) {
                tries = again(attemptId, call, LinkStatus.UNAVAILABLE, tries, e)
            }
        }
    }

    private suspend fun again(
        attemptId: Int,
        call: String,
        status: LinkStatus,
        tries: Int,
        cause: LinkException,
    ): Int {
        recorder.linkError(attemptId, call, status.name)
        if (status !in MAYBE) failure(call, status)
        val next = tries + 1
        if (next > options.timings.repeats) throw DeviceUnreachable("$call: no answer after $next tries", cause)
        return next
    }

    /** InspectUpdateStatus; an attempt that the device does not know is [DeviceStatus.attempt] null. */
    suspend fun inspect(attemptId: Int): DeviceStatus {
        val reply = askStatus(attemptId)
        val missing = reply == null
        val message = reply ?: askStatus(0)
        checkNotNull(message) { "InspectUpdateStatus: the device has no status at all" }
        val attempt = if (missing) null else message.sub("attempt")?.toAttempt()
        return DeviceStatus(checkNotNull(message.sub("device")).toDeviceInfo(), attempt)
    }

    private suspend fun askStatus(attemptId: Int): DynamicMessage? =
        try {
            repeating(attemptId, "InspectUpdateStatus") {
                service.inspectUpdateStatus(msg("InspectUpdateStatusRequest", "attempt_id" to attemptId))
            }
        } catch (e: UpdateCallFailed) {
            if (attemptId != 0 && e.status == LinkStatus.NOT_FOUND.name) null else throw e
        }

    /** OfferUpdate, repeated with the same attempt and manifest; the device answers ALREADY_ACCEPTED. */
    suspend fun offer(
        attemptId: Int,
        manifest: SignedManifest,
        preferredChunk: Int,
    ): OfferResult {
        val signed =
            msg(
                "SignedManifest",
                "body" to manifest.body,
                "key_id" to manifest.keyId,
                "signature" to manifest.signature,
            )
        val reply =
            repeating(attemptId, "OfferUpdate") {
                service.offerUpdate(
                    msg(
                        "OfferUpdateRequest",
                        "attempt_id" to attemptId,
                        "manifest" to signed,
                        "preferred_chunk" to preferredChunk,
                    ),
                )
            }
        return OfferResult(
            attemptId = attemptId,
            decision = Decision.of(reply.number("decision")),
            reason = UpdateReason.of(reply.number("reason")),
            state = UpdateState.of(reply.number("state")),
            offset = reply.long("offset"),
            chunkSize = reply.int("chunk_size"),
            currentAttemptId = reply.int("current_attempt_id"),
            retryDelay = reply.duration("retry_delay"),
        )
    }

    /** ReplayUpdateAttempts: the history of the device, newest first, up to [max] attempts. */
    suspend fun history(max: Int): List<AttemptStatus> =
        ArrayList<AttemptStatus>().also { out ->
            service.replayUpdateAttempts(msg("ReplayUpdateAttemptsRequest", "max_count" to max)).collect { item ->
                item.sub("attempt")?.let { out.add(it.toAttempt()) }
            }
        }
}

package dev.tpp.updates

import dev.tpp.updates.core.AttemptOutcome
import dev.tpp.updates.core.AttemptPhase
import dev.tpp.updates.core.AttemptRecord
import dev.tpp.updates.core.Decision
import dev.tpp.updates.core.ImageSource
import dev.tpp.updates.core.Manifest
import dev.tpp.updates.core.ManifestChecks
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState

private const val READ_BLOCK = 4096
private const val DEFAULT_CHUNK = 192
private const val CHUNK_STEP = 16

/** The offer: the host's own checks, then OfferUpdate (service.md section 4). */
internal class Offers(
    private val calls: Calls,
    private val recorder: Recorder,
) {
    /** The chunk of each attempt that the device accepted. */
    val chunks = HashMap<Int, Int>()

    /** Checks the release, offers it as attempt [attemptId], and records the answer. */
    suspend fun offer(
        release: UpdateRelease,
        attemptId: Int,
        preferredChunk: Int,
        hostChecks: Boolean = true,
    ): OfferResult {
        val options = calls.options
        val body = release.manifest.body
        require(body.size == Manifest.BODY_SIZE) { "BAD_MANIFEST: the body is not ${Manifest.BODY_SIZE} bytes" }
        val manifest = Manifest.decode(body)
        val info = calls.inspect(0).device
        recorder.update(attemptId) {
            it.copy(
                releaseId = release.releaseId,
                targetVersion = manifest.version,
                previousVersion = info.runningVersion,
                size = manifest.imageSize,
                phase = AttemptPhase.PLANNED,
            )
        }
        recorder.time(attemptId, "planned", first = true)
        val refusal = if (hostChecks) ManifestChecks.host(release.manifest, info, options.verifier) else null
        if (refusal != null) return refusedByHost(attemptId, refusal)
        checkImage(manifest, release.image)
        recorder.time(attemptId, "offered", first = true)
        val chunk = if (preferredChunk > 0) preferredChunk else chunkOf(info.maxChunk)
        val result = calls.offer(attemptId, release.manifest, chunk)
        return result.also { record(it) }
    }

    private suspend fun refusedByHost(
        attemptId: Int,
        reason: UpdateReason,
    ): OfferResult {
        recorder.update(attemptId) { it.failed(reason) }
        recorder.time(attemptId, "ended")
        return OfferResult(attemptId, Decision.REFUSED, reason, refusedByHost = true)
    }

    private suspend fun record(result: OfferResult) {
        val attemptId = result.attemptId
        if (result.accepted) {
            chunks[attemptId] = result.chunkSize
            recorder.update(attemptId) {
                it.copy(phase = AttemptPhase.ACTIVE, state = result.state, offset = result.offset)
            }
        } else {
            recorder.update(attemptId) { it.failed(result.reason) }
            recorder.time(attemptId, "ended")
        }
    }

    /**
     * The chunk to use when the offer did not give one: the largest multiple of 16 at most 192 and at most [max].
     */
    fun chunkOf(max: Int): Int {
        val most = if (max in 1 until DEFAULT_CHUNK) max else DEFAULT_CHUNK
        return most - most % CHUNK_STEP
    }

    private suspend fun checkImage(
        manifest: Manifest,
        image: ImageSource,
    ) {
        val problem =
            when {
                image.size != manifest.imageSize -> {
                    "the image has ${image.size} bytes, the manifest says ${manifest.imageSize}"
                }

                !digestOf(image).contentEquals(manifest.imageDigest) -> {
                    "the SHA-256 of the image is not the one of the manifest"
                }

                else -> {
                    null
                }
            }
        if (problem != null) throw ImageMismatch(problem)
    }

    private suspend fun digestOf(image: ImageSource): ByteArray {
        val hash = calls.options.sha256.hash()
        var at = 0L
        while (at < image.size) {
            val block = image.read(at, minOf(READ_BLOCK.toLong(), image.size - at).toInt())
            hash.update(block, 0, block.size)
            at += block.size
        }
        return hash.finish()
    }
}

/** The record [this] closed with [outcome] and [reason]. */
internal fun AttemptRecord.ended(
    outcome: AttemptOutcome,
    reason: UpdateReason,
): AttemptRecord = copy(phase = AttemptPhase.ENDED, outcome = outcome, reason = reason)

/** The record [this] closed as a failure for [reason]. */
internal fun AttemptRecord.failed(reason: UpdateReason): AttemptRecord =
    ended(AttemptOutcome.FAILED, reason).copy(state = UpdateState.FAILED)

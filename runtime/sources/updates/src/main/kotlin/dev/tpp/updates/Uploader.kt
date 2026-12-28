package dev.tpp.updates

import com.google.protobuf.DynamicMessage
import dev.tpp.link.CallFailed
import dev.tpp.link.NotOpen
import dev.tpp.link.StreamingUnsupported
import dev.tpp.link.core.LinkStatus
import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.ImageSource
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow

private const val UNSUPPORTED_TRIES = 5
private const val MAX_PAUSES = 100
private const val MAX_DRAIN_READS = 50

/** The transfer loop of transfer.md section 1: read the device's offset, send from it, read again. */
internal class Uploader(
    private val calls: Calls,
    private val recorder: Recorder,
    private val progress: MutableStateFlow<UploadProgress?>,
    private val events: MutableSharedFlow<UpdateEvent>,
) {
    private val options get() = calls.options

    /**
     * Sends [image] to attempt [attemptId] in chunks of [chunk] bytes until the device has every byte or the attempt
     * ends.
     */
    suspend fun upload(
        attemptId: Int,
        chunk: Int,
        image: ImageSource,
    ): UploadOutcome {
        val loop = Loop()
        var outcome: UploadOutcome? = null
        while (outcome == null) outcome = step(attemptId, chunk, image, loop)
        return outcome
    }

    private suspend fun step(
        attemptId: Int,
        chunk: Int,
        image: ImageSource,
        loop: Loop,
    ): UploadOutcome? {
        val now = read(attemptId, image.size)
        return verdict(now, image.size)
            ?: if (loop.stalled(now.offset)) {
                UploadOutcome.Stalled(now.offset)
            } else {
                afterSegment(loop, sendSegment(attemptId, chunk, image, now, ++loop.segments))
            }
    }

    private suspend fun afterSegment(
        loop: Loop,
        segment: Segment,
    ): UploadOutcome? {
        if (segment == Segment.COUNTED) loop.unsupported = 0
        if (segment != Segment.COUNTED) loop.last = NO_OFFSET
        if (segment == Segment.UNSUPPORTED) {
            if (++loop.unsupported >= UNSUPPORTED_TRIES) return UploadOutcome.Unsupported
            delay(options.timings.pollInterval)
        }
        if (segment == Segment.PAUSED && ++loop.pauses > MAX_PAUSES) {
            throw DeviceUnreachable("the device keeps asking for a pause")
        }
        return null
    }

    private suspend fun read(
        attemptId: Int,
        size: Long,
    ): AttemptStatus {
        val status = calls.inspect(attemptId)
        val now = status.attempt ?: throw UpdateCallFailed("UploadImage", LinkStatus.NOT_FOUND.name)
        val shown = UploadProgress(attemptId, now.state, now.offset, size)
        progress.value = shown
        events.tryEmit(UpdateEvent.Progress(shown))
        recorder.observe(attemptId, now, status.device.runningVersion)
        if (recorder.get(attemptId)?.size != size) recorder.update(attemptId) { it.copy(size = size) }
        if (now.offset > 0) recorder.time(attemptId, "first_byte", first = true)
        return now
    }

    private fun verdict(
        now: AttemptStatus,
        size: Long,
    ): UploadOutcome? =
        when {
            now.ended -> UploadOutcome.Ended(now.state, now.reason)
            now.state.ordinal >= UpdateState.VERIFYING.ordinal -> UploadOutcome.Complete(now.state, size)
            else -> null
        }

    private suspend fun sendSegment(
        attemptId: Int,
        chunk: Int,
        image: ImageSource,
        now: AttemptStatus,
        number: Int,
    ): Segment {
        val size = image.size
        // At the end of the image with no END seen, the last chunk is sent again: the device drops it as a repeat and
        // ends the stream
        val start = if (now.offset >= size) size - (size - 1) % chunk - 1 else now.offset
        var emitted = 0L
        val items =
            flow {
                var at = start
                while (at < size) {
                    val data = image.read(at, minOf(chunk.toLong(), size - at).toInt())
                    emit(msg("UploadImageRequest", "attempt_id" to attemptId, "offset" to at, "data" to data))
                    emitted += data.size
                    at += data.size
                }
            }
        recorder.update(attemptId) { it.copy(segments = it.segments + 1) }
        val result = runCatching { calls.service.uploadImage(items) }
        val repeated = maxOf(0L, minOf(emitted, now.offset - start))
        recorder.update(attemptId) { it.copy(bytesSent = it.bytesSent + emitted, resends = it.resends + repeated) }
        return after(attemptId, number, start, result)
    }

    private suspend fun after(
        attemptId: Int,
        number: Int,
        start: Long,
        result: Result<DynamicMessage>,
    ): Segment {
        val failure = result.exceptionOrNull()
        val reply = result.getOrNull()
        val name = nameOf(failure)
        val stored = reply?.long("stored_offset") ?: NO_OFFSET
        events.tryEmit(UpdateEvent.Segment(attemptId, number, start, stored, name))
        return when {
            reply != null -> refusedOrCounted(reply)
            failure is StreamingUnsupported -> Segment.UNSUPPORTED.also { calls.awaitOpen() }
            failure is NotOpen -> Segment.PAUSED.also { calls.awaitOpen() }
            failure is CallFailed -> afterFailure(attemptId, failure)
            else -> throw checkNotNull(failure)
        }
    }

    private suspend fun afterFailure(
        attemptId: Int,
        failure: CallFailed,
    ): Segment {
        if (failure.status == LinkStatus.UNIMPLEMENTED) calls.failure("UploadImage", failure.status)
        recorder.linkError(attemptId, "UploadImage", failure.status.name)
        if (failure.status != LinkStatus.UNAVAILABLE) return Segment.COUNTED
        drain(attemptId)
        return Segment.PAUSED
    }

    private suspend fun refusedOrCounted(reply: DynamicMessage): Segment {
        val reason = UpdateReason.of(reply.number("reason"))
        if (reason != UpdateReason.BUSY && reason != UpdateReason.BATTERY_LOW) return Segment.COUNTED
        delay(reply.duration("retry_delay").takeIf { it.isPositive() } ?: options.timings.pollInterval)
        return Segment.PAUSED
    }

    /** After UNAVAILABLE: read the status until the offset stops rising (transfer.md section 3). */
    private suspend fun drain(attemptId: Int) {
        calls.awaitOpen()
        var before = NO_OFFSET
        var reads = 0
        var moving = true
        while (moving && reads++ < MAX_DRAIN_READS) {
            val offset = calls.inspect(attemptId).attempt?.offset
            moving = offset != null && offset != before
            if (moving) {
                before = offset ?: NO_OFFSET
                delay(options.timings.pollInterval)
            }
        }
    }
}

private fun nameOf(failure: Throwable?): String =
    when (failure) {
        null -> "reply"
        is CallFailed -> failure.status.name
        else -> failure::class.simpleName.orEmpty()
    }

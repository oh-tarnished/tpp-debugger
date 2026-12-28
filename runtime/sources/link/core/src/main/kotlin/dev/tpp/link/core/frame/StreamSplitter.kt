package dev.tpp.link.core.frame

/** Receives what a [StreamSplitter] finds in a byte stream. The arrays are reused: copy what must outlive the call. */
public interface FrameSink {
    /** A decoded, non-empty unit: [length] bytes of [bytes] from [offset], to be handed to spec 3.5 step 2. */
    public fun onUnit(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    )

    /** A frame was dropped: one of COBS, FRAME_TOO_LONG, EMPTY_FRAME. */
    public fun onDrop(reason: DropReason)
}

/**
 * The receiver of a byte stream (spec 4.4). Bytes arrive in arbitrary chunks; at every 00 the buffered frame is
 * checked and either handed over decoded or dropped with its reason.
 *
 * [maxPacket] is the own max_packet; with [crc] the content may be 4 bytes longer. The buffer holds at most
 * [maxFrame] (Fmax) bytes: a further byte other than 00 sets the overflow flag and it and the following ones
 * are discarded until the next 00. A frame of exactly Fmax bytes is legal.
 */
public class StreamSplitter(
    maxPacket: Int,
    crc: Boolean,
) {
    /** Fmax: the largest frame accepted, counting code bytes and not the delimiter. */
    public val maxFrame: Int = StreamFrames.maxFrame(maxPacket + if (crc) CrcTrailer.SIZE else 0)

    private val buffer = ByteArray(maxFrame)
    private val unit = ByteArray(maxFrame)
    private var size = 0
    private var overflow = false

    /** Processes [length] bytes of [chunk] from [offset], calling [sink] for every frame that ends in them. */
    public fun feed(
        chunk: ByteArray,
        offset: Int,
        length: Int,
        sink: FrameSink,
    ) {
        for (i in offset until offset + length) {
            if (chunk[i] == StreamFrames.DELIMITER) {
                endFrame(sink)
            } else if (size >= maxFrame) {
                overflow = true
            } else {
                buffer[size++] = chunk[i]
            }
        }
    }

    /** Throws away a partial frame, as a receiver MAY after an idle gap of 100 ms or more (spec 4.4). */
    public fun discardPartial() {
        size = 0
        overflow = false
    }

    private fun endFrame(sink: FrameSink) {
        val empty = size == 0
        val tooLong = overflow
        val decoded = if (tooLong || empty) 0 else Cobs.decode(buffer, 0, size, unit, 0)
        discardPartial() // before the sink runs: whatever it does, the next frame starts clean
        when {
            tooLong -> sink.onDrop(DropReason.FRAME_TOO_LONG)
            empty -> sink.onDrop(DropReason.EMPTY_FRAME)
            decoded == Cobs.ERROR -> sink.onDrop(DropReason.COBS)
            decoded == 0 -> sink.onDrop(DropReason.EMPTY_FRAME)
            else -> sink.onUnit(unit, 0, decoded)
        }
    }
}

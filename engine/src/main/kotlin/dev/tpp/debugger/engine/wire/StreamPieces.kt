package dev.tpp.debugger.engine.wire

import dev.tpp.link.core.frame.Cobs
import dev.tpp.link.core.frame.StreamFrames
import java.io.ByteArrayOutputStream

/** No frame of Link is longer here. What has no end by then is something else, for example the text of a console. */
private const val LONGEST = 4096

/** Cuts a stream of bytes after each delimiter (specification of Link, 4.4), so that one piece holds at most one frame. */
internal class StreamPieces {
    private val rest = ByteArrayOutputStream()

    /** The pieces that [chunk] completes. No byte is left out or changed; the start of the next piece is kept. */
    fun take(chunk: ByteArray): List<ByteArray> {
        val pieces = ArrayList<ByteArray>()
        for (byte in chunk) {
            rest.write(byte.toInt())
            if (byte == StreamFrames.DELIMITER || rest.size() >= LONGEST) {
                pieces.add(rest.toByteArray())
                rest.reset()
            }
        }
        return pieces
    }

    /** Forgets a piece that has no end yet. */
    fun reset(): Unit = rest.reset()
}

/** What the frame in [piece] holds, as a carrier with whole units would give it; the bytes as they are when it is no frame; null when there is nothing in it. */
internal fun unframed(piece: ByteArray): ByteArray? {
    val from = piece.indexOfFirst { it != StreamFrames.DELIMITER }
    if (from < 0) return null
    val until = if (piece.last() == StreamFrames.DELIMITER) piece.size - 1 else piece.size
    val content = ByteArray(until - from)
    val size = Cobs.decode(piece, from, until - from, content, 0)
    return if (size == Cobs.ERROR) piece.copyOfRange(from, until) else content.copyOf(size)
}

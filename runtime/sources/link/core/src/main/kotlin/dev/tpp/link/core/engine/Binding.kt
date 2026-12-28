package dev.tpp.link.core.engine

import dev.tpp.link.core.TransportFacts
import dev.tpp.link.core.frame.CrcTrailer
import dev.tpp.link.core.frame.StreamFrames

private const val MIN_UNIT = 20
private const val MIN_UNIT_WITH_CRC = MIN_UNIT + CrcTrailer.SIZE

/** The largest unit: at most 65535 bytes in both APIs (spec 4.2, api.md 5.2); a larger mtu is INVALID_ARGUMENT. */
internal const val MAX_UNIT = 65535

/**
 * What the transport facts turn on (spec 4.2) and the sizes that follow: the CRC trailer, the stream frame, the
 * usable packet size, the size of a unit, and the time the last frame was taken (the extra 00 of spec 4.4).
 */
internal class Binding(
    facts: TransportFacts,
) {
    /** The CRC trailer is on: integrity or ordered is false (spec 4.2). */
    val crc: Boolean = !facts.integrity || !facts.ordered

    /** The stream frame is on: boundaries is false. */
    val framed: Boolean = !facts.boundaries

    /** The RELIABLE capability of HELLO: reliable and ordered while connected (spec 3.4). Q15 */
    val reliable: Boolean = facts.reliable && facts.ordered

    /** The transport unit size now, at most [MAX_UNIT] (the configuration check has refused a larger one). */
    var mtu: Int = facts.mtu
        private set

    private var lastFrame = Times.NEVER

    /** The usable packet size of this side (spec 4.2): the unit less the trailer on a datagram binding. */
    fun usablePacketSize(): Int = if (crc && !framed) mtu - CrcTrailer.SIZE else mtu

    /** True when [newMtu] is a valid unit size: 20 (24 with the trailer on a datagram binding) to [MAX_UNIT]. */
    fun accepts(newMtu: Int): Boolean = newMtu in (if (crc && !framed) MIN_UNIT_WITH_CRC else MIN_UNIT)..MAX_UNIT

    /** Takes [newMtu] as the unit size; the caller has checked [accepts]. */
    fun changeMtu(newMtu: Int) {
        mtu = newMtu
    }

    /** The size of the buffer for one unit, framing included (api.md 2: 1 + Fmax + 1 on a stream binding). */
    fun wireUnitSize(): Int =
        if (framed) {
            StreamFrames.unitSize(mtu + if (crc) CrcTrailer.SIZE else 0, leadingZero = true)
        } else {
            mtu
        }

    /** The transport came up: the next frame is the first one and has the extra 00. */
    fun restartFrames() {
        lastFrame = Times.NEVER
    }

    /** A frame is taken at [nowMs]: true when it needs the extra 00 in front (first one, or 100 ms after the last). */
    fun takeFrame(nowMs: Long): Boolean {
        val leading = Times.elapsed(lastFrame, nowMs, StreamFrames.IDLE_GAP_MS)
        lastFrame = nowMs
        return leading
    }
}

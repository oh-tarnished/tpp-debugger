package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.packet.AckPacket
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.FinalAck
import dev.tpp.link.core.packet.ProgressAck

private const val SEQ_MASK = 255

/** The receiver variables of one channel (spec 5.2) and its pending ACKs (spec 5.3: flags, not queues). */
internal class RxState {
    /** The next acknowledged seq. */
    var expected = 0

    /** The status of the last finished acknowledged message, and whether one exists in this session. */
    var lastStatus = 0
    var finished = false

    /** The last accepted best-effort seq, and whether there is one. */
    var lastBe = 0
    var haveBe = false
    var finalPending = false
    var progressSeq = 0

    /** The offset of the pending progress ACK, 0 when none is pending. */
    var progressOffset = 0

    /** The acknowledged message is finished with [status]: the next seq is expected, a final ACK is pending. */
    fun finish(status: Int) {
        lastStatus = status
        finished = true
        expected = (expected + 1) and SEQ_MASK
        markFinal()
    }

    /** Marks the final ACK for the last status pending; it supersedes a pending progress ACK. */
    fun markFinal() {
        finalPending = true
        progressOffset = 0
    }

    /** Marks a progress ACK pending with [seq] and [offset]; a later mark overwrites it. */
    fun markProgress(
        seq: Int,
        offset: Int,
    ) {
        progressSeq = seq
        progressOffset = offset
    }

    /** The ACK that is pending, final before progress, built now from the state (spec 5.3), or null. */
    fun takeAck(channel: Int): AckPacket? =
        when {
            finalPending -> FinalAck(channel, lastStatus, (expected - 1) and SEQ_MASK).also { finalPending = false }
            progressOffset > 0 -> ProgressAck(channel, progressSeq, progressOffset).also { progressOffset = 0 }
            else -> null
        }

    /** Forgets everything: a new session. */
    fun clear() {
        expected = 0
        lastStatus = AckStatus.OK
        finished = false
        lastBe = 0
        haveBe = false
        finalPending = false
        progressSeq = 0
        progressOffset = 0
    }
}

/** The receive state of every channel and the global answer for an absent channel (spec 5.1, 5.3, 5.5 item 3). */
internal class AckOut(
    channels: Int,
) {
    /** The states, by channel. */
    val states: List<RxState> = List(channels) { RxState() }
    private var absentChannel = -1
    private var absentSeq = 0

    /** The one pending answer for a channel this side does not have: UNSUPPORTED; a newer one replaces it. */
    fun markAbsent(
        channel: Int,
        seq: Int,
    ) {
        absentChannel = channel
        absentSeq = seq
    }

    /** The next pending ACK: by channel, lowest first, then the answer for an absent channel (spec 5.5 item 3). */
    fun take(): AckPacket? = states.indices.firstNotNullOfOrNull { states[it].takeAck(it) } ?: takeAbsent()

    /** Forgets every pending ACK and every receive variable. */
    fun clear() {
        states.forEach { it.clear() }
        absentChannel = -1
    }

    private fun takeAbsent(): AckPacket? =
        if (absentChannel < 0) {
            null
        } else {
            FinalAck(absentChannel, AckStatus.UNSUPPORTED, absentSeq).also { absentChannel = -1 }
        }
}

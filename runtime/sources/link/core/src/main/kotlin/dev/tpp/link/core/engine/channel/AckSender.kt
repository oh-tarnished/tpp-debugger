package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.SessionLostCause
import dev.tpp.link.core.engine.TimerKind
import dev.tpp.link.core.packet.DataPacket

private const val SEQ_MASK = 255
private const val BUSY_FIRST_MS = 100L
private const val BUSY_CAP_MS = 3200L

/**
 * The sender of acknowledged messages of one channel (spec 6.1, 6.4, 6.6, 14.2): at most one message in flight, with
 * its retransmission timer and its BUSY resend timer. The ACKs that come for it are handled by [AckAcks].
 */
internal class AckSender(
    private val env: ChannelEnv,
    private val channel: Int,
) {
    /** The message in flight, from its acceptance into a slot until its end. */
    var flight: Flight? = null
        private set
    private var nextSeq = 0

    /** The retransmission timer expired: the message goes again from the acked offset, or the session is lost. */
    private val retransmit =
        OneShotTimer(TimerKind.ACK_TIMEOUT) {
            val f = flight
            val both = env.bothReliable()
            if (f != null && f.retries >= env.timing.retries(both)) {
                env.port.lose(SessionLostCause.RETRIES)
            } else if (f != null) {
                f.retries++
                f.timeout = minOf(f.timeout * 2, env.timing.cap(both))
                f.nextOffset = f.ackedOffset
                f.outstanding.clear()
                f.repeating = true
                f.phase = Phase.SENDING
            }
        }

    /** The BUSY delay is over: the same content goes again as a new message with the next seq (spec 6.6). */
    private val resendTimer =
        OneShotTimer(TimerKind.BUSY_RESEND) {
            val f = flight
            if (f != null) {
                f.restart(nextSeq, env.timing.initial(env.bothReliable()))
                f.sends++
                nextSeq = (nextSeq + 1) and SEQ_MASK
            }
        }

    init {
        env.services.timers.add(retransmit)
        env.services.timers.add(resendTimer)
    }

    /** Accepts [message] as the message in flight (the caller checked that there is none); it takes the next seq. */
    fun accept(message: TxMessage) {
        val started = Flight(message)
        started.restart(nextSeq, env.timing.initial(env.bothReliable()))
        nextSeq = (nextSeq + 1) and SEQ_MASK
        flight = started
    }

    /** True when a packet can be taken now: the message is SENDING and the fragment window (spec 6.1) allows it. */
    fun ready(): Boolean {
        val f = flight
        return f != null && f.phase == Phase.SENDING &&
            (!env.progressInUse() || f.outstanding.size < env.session.peer.fragWindow)
    }

    /** True when the next packet is one that was taken before a retransmission timer expired. */
    val repeating: Boolean get() = flight?.repeating == true

    /** Takes the next packet of the message in flight (the caller has checked [ready]) and arms the timer. */
    fun take(nowMs: Long): DataPacket {
        val f = checkNotNull(flight)
        if (f.packetSize == 0) {
            f.packetSize = env.packetSize(f.message)
            f.message.owner?.beforeFirstPacket(f.message, nowMs)
        }
        val cut = Cutter.cut(f.message, f.seq, f.nextOffset, f.packetSize)
        if (f.repeating) env.counters.add(LinkCounter.RETRANSMITS)
        f.repeating = f.repeating && cut.end < f.sentEnd
        f.nextOffset = cut.end
        f.sentEnd = maxOf(f.sentEnd, cut.end)
        f.fragmented = f.fragmented || cut.packet.fragment != null
        if (env.progressInUse()) f.outstanding.addLast(cut.end)
        if (cut.end >= f.message.payload.size) f.phase = Phase.WAITING
        retransmit.start(nowMs, f.timeout)
        return cut.packet
    }

    /** Starts the retransmission timer again with the current timeout (a progress ACK advanced, spec 6.3). */
    fun rearm(nowMs: Long) {
        flight?.let { retransmit.start(nowMs, it.timeout) }
    }

    /** A BUSY ACK came for the message: it waits 100 ms, 200, ... 3200 ms from now and then goes again (spec 6.6). */
    fun waitForResend(nowMs: Long) {
        val f = checkNotNull(flight)
        retransmit.stop()
        f.phase = Phase.BUSY_WAIT
        f.outstanding.clear()
        resendTimer.start(nowMs, minOf(BUSY_FIRST_MS shl (f.sends - 1), BUSY_CAP_MS))
    }

    /** The message ended with [outcome]: the slot and the position are free, its owner is told, then CAN_SEND. */
    fun finish(outcome: Int) {
        val f = flight
        flight = null
        retransmit.stop()
        resendTimer.stop()
        if (f != null) {
            if (channel != 0 && f.message.needsSlot) env.txSlots.release()
            f.message.owner?.finished(f.message, outcome)
            if (flight == null) env.calls.nextForPosition(channel)?.let { accept(it) } // Q35: a waiting CANCEL first
            env.canSend.freed()
        }
    }

    /**
     * Drops [message] when it is the message in flight and no packet of it was taken (it waits for the scheduler or for
     * a resend after BUSY, spec 7.4): the slot and the position are free, no seq is consumed, and its owner is not
     * told. Returns false and does nothing otherwise.
     */
    fun dropUntaken(message: TxMessage): Boolean {
        val f = flight
        val untaken = isUntaken(message)
        if (f != null && untaken) {
            if (f.phase != Phase.BUSY_WAIT) nextSeq = f.seq // spec 5.2: next_ack is set back
            flight = null
            retransmit.stop()
            resendTimer.stop()
            if (channel != 0 && message.needsSlot) env.txSlots.release()
            if (flight == null) env.calls.nextForPosition(channel)?.let { accept(it) } // Q35: a waiting CANCEL first
            env.canSend.freed()
        }
        return untaken
    }

    /** The session ended (the pool and the flag are cleared already): the message fails, sequence numbers restart. */
    fun endSession() {
        val f = flight
        flight = null
        nextSeq = 0
        retransmit.stop()
        resendTimer.stop()
        f?.message?.owner?.finished(f.message, OUTCOME_LOST)
    }

    /** The packet size kept for the message if it uses it (spec 4.2), else 0. */
    fun keptSize(): Int {
        val f = flight?.takeIf { it.phase != Phase.BUSY_WAIT && it.packetSize > 0 }
        return if (f == null) 0 else f.packetSize + env.overhead(f.message)
    }
}

/** True when [message] is the message in flight of this sender and no packet of it was taken (spec 7.4). */
internal fun AckSender.isUntaken(message: TxMessage): Boolean {
    val f = flight
    return f != null && f.message === message && (f.phase == Phase.BUSY_WAIT || f.sentEnd < 0)
}

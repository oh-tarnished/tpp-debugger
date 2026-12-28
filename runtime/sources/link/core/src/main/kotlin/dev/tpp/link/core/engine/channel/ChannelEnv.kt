package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.LinkEventCode
import dev.tpp.link.core.engine.Counters
import dev.tpp.link.core.engine.Reporter
import dev.tpp.link.core.engine.Services
import dev.tpp.link.core.engine.SessionPort
import dev.tpp.link.core.engine.security.OP_SECURE
import dev.tpp.link.core.engine.security.Sizes.SEAL_BYTES

private const val DEFAULT_SLOTS = 2
private const val DEFAULT_FRAG_WINDOW = 8
private const val DEFAULT_REASSEMBLY_MS = 3000L
private const val ACK_MS = 400L
private const val ACK_CAP_MS = 3200L
private const val ACK_RETRIES = 5
private const val RELIABLE_ACK_MS = 2000L
private const val RELIABLE_ACK_CAP_MS = 8000L
private const val RELIABLE_RETRIES = 2

/** The settings with their defaults filled in (api.md 2: 0 = default; spec 6.5 and 13). */
internal class Limits(
    config: LinkConfig,
) {
    val channels: Int = config.channels
    val maxMessage: Int = config.maxMessage
    val txSlots: Int = if (config.txSlots == 0) DEFAULT_SLOTS else config.txSlots
    val rxSlots: Int = if (config.rxSlots == 0) DEFAULT_SLOTS else config.rxSlots
    val fragWindow: Int = if (config.fragWindow == 0) DEFAULT_FRAG_WINDOW else config.fragWindow

    /** The stream_window W of this side (spec 7.7): 0 means that the kinds 4 to 8 are unknown kinds. */
    val streamWindow: Int = config.streamWindow
    val reassemblyMs: Long =
        if (config.reassemblyTimeoutMs == 0) DEFAULT_REASSEMBLY_MS else config.reassemblyTimeoutMs.toLong()
}

/** The retransmission timer of spec 6.5: it depends on whether both sides are RELIABLE. */
internal class AckTiming(
    private val config: LinkConfig,
) {
    /** The first ack_timeout. */
    fun initial(bothReliable: Boolean): Long =
        when {
            config.ackTimeoutMs > 0 -> config.ackTimeoutMs.toLong()
            bothReliable -> RELIABLE_ACK_MS
            else -> ACK_MS
        }

    /** The largest ack_timeout; Q26: the default cap of the mode, never below the first timeout. */
    fun cap(bothReliable: Boolean): Long {
        // Q26: a configured ack_timeout keeps the default cap
        val mode = if (bothReliable) RELIABLE_ACK_CAP_MS else ACK_CAP_MS
        return maxOf(initial(bothReliable), mode)
    }

    /** The retransmissions allowed before the session is lost. */
    fun retries(bothReliable: Boolean): Int =
        when {
            config.retries > 0 -> config.retries
            bothReliable -> RELIABLE_RETRIES
            else -> ACK_RETRIES
        }
}

/** A pool of transmit slots (spec 6.7, 13): shared by channels 1..15. */
internal class SlotPool(
    private val capacity: Int,
) {
    private var used = 0

    /** True when a slot is free. */
    val hasFree: Boolean get() = used < capacity

    /** Takes a slot; false when none is free. */
    fun take(): Boolean {
        val free = hasFree
        if (free) used++
        return free
    }

    /** Gives a slot back. */
    fun release() {
        if (used > 0) used--
    }

    /** Gives every slot back (the session ended). */
    fun clear() {
        used = 0
    }
}

/** The "can send" flag of spec 6.7: a WOULD_BLOCK sets it, a freed slot or position reports CAN_SEND once. */
internal class CanSend(
    private val counters: Counters,
    private val reporter: Reporter,
) {
    private var flag = false
    private var holds = 0
    private var owed = false

    /** A send call returned WOULD_BLOCK. */
    fun blocked() {
        flag = true
        counters.add(LinkCounter.WOULD_BLOCK)
    }

    /** A transmit slot or a channel position became free: CAN_SEND if the flag is set. */
    fun freed() {
        if (holds > 0) {
            owed = owed || flag
        } else if (flag) {
            flag = false
            reporter.event(LinkEventCode.CAN_SEND)
        }
    }

    /** A session loss clears the flag without the event. */
    fun clear() {
        flag = false
        owed = false
    }

    /**
     * Runs [block]; a CAN_SEND that falls due inside it is reported when it ends, after the completion that [block]
     * reports (spec 6.7: when a step also completes a call, the completion is reported first).
     */
    fun <T> deferring(block: () -> T): T {
        holds++
        try {
            return block()
        } finally {
            holds--
            if (holds == 0 && owed) {
                owed = false
                freed()
            }
        }
    }
}

/** What the parts of the channel layer share. */
internal class ChannelEnv(
    val services: Services,
    val port: SessionPort,
) {
    val session = services.session
    val counters = services.counters
    val reporter = services.reporter
    val limits = Limits(services.config)
    val timing = AckTiming(services.config)
    val txSlots = SlotPool(limits.txSlots)
    val canSend = CanSend(counters, reporter)

    /** True when this side streams (its stream_window is not 0, spec 7.7): the kinds 4 to 8 are known kinds. */
    val streaming: Boolean = limits.streamWindow > 0

    /** The calls layer (spec 7): who holds the channel positions for waiting CANCELs; set by [Channels]. */
    var calls: CallLayer = NoCalls

    /** True when both sides are RELIABLE: no progress ACKs, no window, the long timeouts (spec 4.2). */
    fun bothReliable(): Boolean = services.binding.reliable && session.peer.reliable

    /** True when progress ACKs, the fragment window and the short timeouts are in use: not both sides are RELIABLE. */
    fun progressInUse(): Boolean = !bothReliable()

    /** The packet size for a message that starts now (spec 4.2). */
    fun packetSize(): Int = minOf(services.binding.usablePacketSize(), session.peer.maxPacket)

    /** What a SEALED packet adds to [message] when it travels sealed (spec 3.7, 4.2): 21, else 0. */
    fun overhead(message: TxMessage): Int {
        val handshake = message.channel == 0 && message.kind == OP_SECURE
        return if (services.secure?.keyed == true && !handshake) SEAL_BYTES else 0
    }

    /** The packet size of [message] (spec 4.2): [packetSize] less the 21 bytes of a SEALED packet if it needs them. */
    fun packetSize(message: TxMessage): Int = packetSize() - overhead(message)
}

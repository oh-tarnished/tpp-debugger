package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkCore
import dev.tpp.link.core.engine.security.SECURE_BIT
import dev.tpp.link.core.packet.HelloPacket

private const val FIRST_INTERVAL_MS = 500L
private const val MAX_INTERVAL_MS = 4000L
private const val RATE_MS = 100L
private const val DEFAULT_FRAG_WINDOW = 8
private const val WINDOW_SHIFT = 4 // spec 3.4: the stream_window W is in bits 7-4 of the capabilities

/** RELIABLE (bit 0), SECURE (bit 1, a required side), stream_window (bits 7-4) of the capabilities (spec 3.4). */
private fun capabilities(services: Services): Int =
    (if (services.binding.reliable) 1 else 0) or
        (if (services.secure != null) SECURE_BIT else 0) or
        (services.config.streamWindow shl WINDOW_SHIFT)

/** The version byte of v1: highest 1, lowest 1. */
internal const val OWN_VERSION = 1

/**
 * The HELLOs I send (spec 8.2): the one pending flag, the repeat schedule (500 ms, doubled after each timer-driven
 * send, 4000 ms at most, counted from the moment the HELLO is taken), the HELLO rate of a session and the limit of
 * stray-caused HELLOs. A HELLO is built when it is taken.
 */
internal class HelloSender(
    private val services: Services,
) : TimerOwner {
    override val kind: TimerKind = TimerKind.HELLO_REPEAT

    /** The time of the next timer-driven HELLO; none while no schedule runs or its HELLO is not taken yet (Q16). */
    override var deadline: Long = LinkCore.NO_DEADLINE
        private set

    private var pending = false
    private var scheduled = false
    private var strayCaused = false
    private var interval = FIRST_INTERVAL_MS
    private var lastTaken = Times.NEVER
    private var lastStrayTaken = Times.NEVER

    /** Every entry into state HELLO: a HELLO now, the next after 500 ms, no stray HELLO sent yet. */
    fun enterHello() {
        pending = true
        scheduled = true
        strayCaused = false
        interval = FIRST_INTERVAL_MS
        deadline = LinkCore.NO_DEADLINE
        lastStrayTaken = Times.NEVER
    }

    /** The state left HELLO for ESTABLISHED: the repeat stops; a pending HELLO stays. */
    fun stopRepeat() {
        scheduled = false
        strayCaused = false
        deadline = LinkCore.NO_DEADLINE
    }

    /** The state is CLOSED: nothing is pending and nothing repeats. */
    fun clear() {
        stopRepeat()
        pending = false
    }

    /** "Send a HELLO" with no limit: reply in state HELLO, on entering ESTABLISHED, reply to an incompatible one. */
    fun send() {
        pending = true
    }

    /** "Send a HELLO" in ESTABLISHED or OPEN: only if 100 ms or more passed since a HELLO was taken (spec 8.2). */
    fun sendLimited(nowMs: Long) {
        if (Times.elapsed(lastTaken, nowMs, RATE_MS)) pending = true
    }

    /** A stray DATA or ACK in state HELLO: a HELLO if 100 ms passed since the last stray-caused one (spec 6.5). */
    fun sendStray(nowMs: Long) {
        if (Times.elapsed(lastStrayTaken, nowMs, RATE_MS)) {
            pending = true
            strayCaused = true
        }
    }

    /** The repeat timer: the HELLO is pending; the next deadline is set when it is taken. */
    override fun fire(nowMs: Long) {
        pending = true
        scheduled = true
        deadline = LinkCore.NO_DEADLINE
    }

    /** Takes the pending HELLO at [nowMs], built from the session as it is now, or null. Every cause counts (Q17). */
    fun take(nowMs: Long): HelloPacket? {
        val hello = if (pending) current() else null
        if (hello != null) {
            pending = false
            lastTaken = nowMs
            if (strayCaused) lastStrayTaken = nowMs
            if (scheduled) {
                deadline = Times.plus(nowMs, interval)
                interval = minOf(interval * 2, MAX_INTERVAL_MS)
            }
            strayCaused = false
            scheduled = false
        }
        return hello
    }

    /** The HELLO of this side as it is sent now. Bytes 1 and 10 to 17 are the same in every HELLO of one nonce. */
    fun current(): HelloPacket {
        val config = services.config
        val session = services.session
        return HelloPacket(
            echo = session.isOpenSession,
            highestVersion = OWN_VERSION,
            lowestVersion = OWN_VERSION,
            myNonce = session.myNonce,
            echoNonce = session.peerNonce,
            maxPacket = config.maxPacket,
            maxMessage = config.maxMessage,
            fragWindow = if (config.fragWindow == 0) DEFAULT_FRAG_WINDOW else config.fragWindow,
            capabilities = capabilities(services),
            namesCount = config.namesCount,
        )
    }
}

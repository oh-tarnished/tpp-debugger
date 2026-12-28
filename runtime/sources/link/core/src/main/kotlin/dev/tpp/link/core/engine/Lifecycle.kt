package dev.tpp.link.core.engine

import dev.tpp.link.core.AckStatus
import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.LinkCounter
import dev.tpp.link.core.LinkEventCode
import dev.tpp.link.core.LinkState
import dev.tpp.link.core.NonceSource
import dev.tpp.link.core.SessionLostCause

private const val DEFAULT_SETUP_TIMEOUT_MS = 10_000L

/**
 * The transitions of the session (spec 8.1, 8.5 to 8.7, 14.1): transport up and down, local close, ESTABLISHED, OPEN
 * and the session lost. It is also the [SessionPort] of the channel layer. Every change of state happens before the
 * callbacks it causes are reported (spec 8.7).
 */
internal class Lifecycle(
    private val services: Services,
    private val nonces: NonceSource,
    private val hello: HelloSender,
) : SessionPort {
    /** The channel layer; set once, right after it is built. */
    lateinit var channels: ChannelLayer

    private val session = services.session
    private val setup = SetupTimer(setupTimeoutMs(services.config)) { lose(SessionLostCause.SETUP_TIMEOUT) }

    init {
        services.timers.add(setup)
    }

    /** Transport up: in CLOSED start the handshake with [nonce]; else nothing happens. A queued CLOSE goes (Q18). */
    fun up(nonce: UInt) {
        if (session.state == LinkState.CLOSED) {
            channels.discardClose()
            services.secure?.sessionEnded(false) // a CLOSE that was not taken is gone, and its key with it
            session.myNonce = nonce
            services.binding.restartFrames()
            enterHello()
        }
    }

    /** Transport down: CLOSED at once; a session that existed is lost with TRANSPORT_DOWN (spec 8.3, 8.7). */
    fun down() {
        channels.discardClose()
        when (session.state) {
            LinkState.CLOSED -> Unit
            LinkState.HELLO -> end(LinkState.CLOSED, null)
            else -> end(LinkState.CLOSED, SessionLostCause.TRANSPORT_DOWN)
        }
        services.secure?.sessionEnded(false)
    }

    /** Local close (spec 8.5): in HELLO nothing is sent; from an open session the CLOSE is queued, no event. */
    fun close(
        reason: Int,
        nowMs: Long,
    ) {
        val existed = session.isOpenSession
        if (session.state != LinkState.CLOSED) end(LinkState.CLOSED, null, keepSend = existed)
        val secure = services.secure
        // a required side that is not keyed has no key to seal a CLOSE and sends none (spec 8.5)
        if (existed && (secure == null || secure.keyed)) channels.queueClose(reason, nowMs)
    }

    /** My nonce echoed in state HELLO: ESTABLISHED, one HELLO, the SETUP, setup_timeout (spec 8.2 step 3). */
    fun establish(nowMs: Long) {
        session.state = LinkState.ESTABLISHED
        hello.stopRepeat()
        hello.send()
        setup.start(nowMs)
        channels.established(nowMs)
    }

    /** My own nonce came back in state HELLO: ask for another; the next timer-driven HELLO carries it (Q22). */
    fun replaceNonce() {
        session.myNonce = nonces.fresh(session)
    }

    override fun lose(cause: SessionLostCause) {
        if (session.isOpenSession) end(LinkState.HELLO, cause)
    }

    override fun open(agreedIds: Int) {
        if (session.state == LinkState.ESTABLISHED) {
            session.state = LinkState.OPEN
            setup.stop()
            services.counters.add(LinkCounter.SESSIONS_OPENED)
            services.reporter.event(LinkEventCode.OPEN, agreedIds)
        }
    }

    override fun setupRefused(status: AckStatus) {
        setup.stop()
        services.reporter.event(LinkEventCode.ESTABLISHED_NOT_OPEN, status.code)
    }

    private fun enterHello() {
        session.state = LinkState.HELLO
        session.peerNonce = 0u
        session.incompatibleNonce = 0u // Q19
        hello.enterHello()
    }

    /** The session ends for [next]: HELLO (new nonce) or CLOSED; [cause], if not null, is reported as SESSION_LOST. */
    private fun end(
        next: LinkState,
        cause: SessionLostCause?,
        keepSend: Boolean = false,
    ) {
        val existed = session.isOpenSession
        // Q148: the nonce source is the one call that may fail before the state changes: ask it first
        val fresh = if (next == LinkState.HELLO) nonces.fresh(session) else 0u
        setup.stop()
        session.clearAgreement()
        services.secure?.sessionEnded(keepSend) // the handshake, the keys, the counters and the window go (spec 8.7)
        if (next == LinkState.HELLO) {
            session.myNonce = fresh
            enterHello()
        } else {
            session.state = next
            hello.clear()
        }
        if (existed) {
            services.counters.add(LinkCounter.SESSIONS_LOST)
            // every table is cleared before the first completion is reported (spec 8.7)
            services.reporter.holding { channels.sessionEnded() }
            if (cause != null) services.reporter.event(LinkEventCode.SESSION_LOST, cause.code)
        }
    }
}

/** The next nonce of this source, made distinct from the nonces of [data] (Q22). */
private fun NonceSource.fresh(data: SessionData): UInt = distinctNonce(nextNonce(), data.myNonce, data.peerNonce)

/**
 * Q22: the core never uses a nonce that is 0, equal to its previous own nonce or equal to the peer nonce last seen
 * (spec 8.1): such a value from the source becomes the previous own nonce plus 1, skipping 0, and while that is one of
 * the three again, plus 1 more. The first nonce, given to transportUp, is not changed (Q20).
 */
internal fun distinctNonce(
    candidate: UInt,
    previous: UInt,
    peer: UInt,
): UInt {
    fun taken(value: UInt) = value == 0u || value == previous || value == peer

    var value = candidate
    if (taken(value)) value = previous + 1u
    while (taken(value)) value += 1u
    return value
}

private fun setupTimeoutMs(config: LinkConfig): Long =
    if (config.setupTimeoutMs == 0) DEFAULT_SETUP_TIMEOUT_MS else config.setupTimeoutMs.toLong()

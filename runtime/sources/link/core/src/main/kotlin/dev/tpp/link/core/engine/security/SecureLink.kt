package dev.tpp.link.core.engine.security

import dev.tpp.link.core.LinkEventCode
import dev.tpp.link.core.SecurityConfig
import dev.tpp.link.core.engine.HelloSender
import dev.tpp.link.core.engine.Services
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.HelloPacket

/** HELLO capabilities bit 1: this side is required (spec 3.4, 10.2). A hint for diagnostics. */
internal const val SECURE_BIT = 2

/** The channel 0 opcode of a SECURE message (spec 8.5). */
internal const val OP_SECURE = 3

/**
 * The protection of one link (spec 3.7, 8.6, 10): the flags of the handshake, the keys, and what the receive and send
 * paths ask. A link has one only when its [LinkConfig] has a [SecurityConfig]; without it nothing here exists. The
 * Noise steps are [Handshake], the keys and counters [channel]. This design needs an independent review (spec 10).
 */
internal class SecureLink(
    val services: Services,
    val config: SecurityConfig,
    private val hello: HelloSender,
) {
    val session = services.session

    /** The cipher keys, the send counter and the replay window. */
    val channel = SealedChannel(config.crypto, services.counters)
    val handshake = Handshake(this)

    /** This side is the Noise initiator of the session (the larger my_nonce). */
    var initiator = false

    /** The own SECURE message has final ACK OK. */
    var ownAcked = false
    private var setupQueued = false

    /** The note of spec 3.7: the message that channel 0 finished last was a SECURE message that arrived plain. */
    var note = false
        private set

    /** The packet being processed arrived plain (set by the receive pipeline). */
    var rxPlain = false

    /** secure_refused of spec 8.1: not keyed for the rest of the session. */
    var refused = false
        private set
    private var reported = false

    /** The side did not start (unit floor, own key, crypto interface): it answers with [startStatus]. */
    var noStart = false
        private set
    var startStatus = 0
        private set

    /** This side holds its keys (spec 8.1). */
    val keyed: Boolean get() = channel.keyed

    /** The HELLO of this side as it is sent: the prologue binds its fields. */
    fun ownHello(): HelloPacket = hello.current()

    /**
     * ESTABLISHED at a required side (spec 8.2 step 3, 10.3): SECURITY_DIFFERS, the roles, the unit floor [usable], the
     * own key. The payload of SECURE message 1 for the initiator, null when none is to be sent.
     */
    fun established(usable: Int): ByteArray? {
        if (!session.peer.secure) services.reporter.event(LinkEventCode.SECURITY_DIFFERS)
        initiator = session.myNonce > session.peerNonce
        return when {
            usable < Sizes.FLOOR -> null.also { didNotStart(AckStatus.TOO_LARGE) }
            initiator -> handshake.start()
            else -> null
        }
    }

    /** The side does not start: it refuses and answers a SECURE message of its peer with [status] (spec 10.3). */
    fun didNotStart(status: Int) {
        noStart = true
        startStatus = status
        refuse(status)
    }

    /** secure_refused (spec 8.6): keys and handshake wiped, not keyed, SECURITY_REFUSED once in a session. */
    fun refuse(status: Int) {
        handshake.clear()
        channel.clear()
        refused = true
        if (!reported) {
            reported = true
            services.reporter.event(LinkEventCode.SECURITY_REFUSED, status)
        }
    }

    /** The own SECURE message ended with [status]: acknowledged, or one of the five refusals (spec 8.6). */
    fun acked(status: Int) {
        if (status == AckStatus.OK) {
            ownAcked = true
        } else if (status in REFUSALS) {
            refuse(status)
        }
    }

    /** True once when the SETUP is due: keyed, the own SECURE message acknowledged, not refused (spec 10.3 flow). */
    fun wantSetup(): Boolean {
        val due = keyed && ownAcked && !refused && !setupQueued
        if (due) setupQueued = true
        return due
    }

    /** A message of channel 0 of [kind] finished: the note for the final ACK of a SECURE message (spec 3.7). */
    fun finished(kind: Int) {
        note = kind == OP_SECURE && rxPlain
    }

    /** The session ended: everything of the handshake, the keys, the counters and the window go (spec 8.7). */
    fun sessionEnded(keepSend: Boolean) {
        handshake.reset()
        if (keepSend && keyed) channel.keepSendOnly() else channel.clear()
        initiator = false
        ownAcked = false
        setupQueued = false
        note = false
        rxPlain = false
        refused = false
        reported = false
        noStart = false
        startStatus = 0
    }

    private companion object {
        val REFUSALS =
            setOf(
                AckStatus.UNSUPPORTED,
                AckStatus.UNKNOWN_ID,
                AckStatus.MALFORMED,
                AckStatus.AUTH,
                AckStatus.TOO_LARGE,
            )
    }
}

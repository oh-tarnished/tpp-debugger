package dev.tpp.link.core.engine.control

import dev.tpp.link.core.LinkCompletion
import dev.tpp.link.core.LinkResult
import dev.tpp.link.core.SessionLostCause
import dev.tpp.link.core.engine.channel.ChannelEnv
import dev.tpp.link.core.engine.channel.ChannelSenders
import dev.tpp.link.core.engine.channel.OUTCOME_LOST
import dev.tpp.link.core.engine.channel.TxMessage
import dev.tpp.link.core.engine.channel.TxOwner
import dev.tpp.link.core.engine.channel.completionStatus
import dev.tpp.link.core.engine.security.OP_SECURE
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.AckStatus as WireStatus

internal const val OP_SETUP = 0
internal const val OP_PING = 1
internal const val OP_CLOSE = 2
private const val MAX_PING = 8

/**
 * Channel 0 (spec 8.5, 8.6): SETUP with its agreement, PING and CLOSE. It knows whether the peer's SETUP was processed
 * (receive-ready) and whether mine was acknowledged, and tells the session when both are true.
 */
internal class Control(
    private val env: ChannelEnv,
    private val senders: ChannelSenders,
) {
    private val agreement = Agreement(env)

    /** What channel 0 does for a required side (spec 10.3). */
    val secure = SecureControl(env, senders) { queueSetup() }
    private var acknowledged = false

    /** True once the peer's SETUP was processed with OK: this side accepts application messages (spec 5.4 step 3). */
    var setupReceived = false
        private set

    /** True once the peer's SETUP was processed with OK or refused: another SETUP is not processed (spec 8.5, Q146). */
    private var setupDone = false

    /**
     * Step 4 of spec 5.4 for channel 0: an opcode above CLOSE, or a second SETUP, is UNSUPPORTED; SECURE is known to a
     * required side only (spec 8.5).
     */
    fun opcodeStatus(opcode: Int): Int {
        val second = opcode == OP_SETUP && setupDone
        val unknown = opcode > OP_CLOSE && !(opcode == OP_SECURE && env.services.secure != null)
        return if (unknown || second) AckStatus.UNSUPPORTED else AckStatus.OK
    }

    /** A complete message of channel 0 with [opcode] and [payload]: the answer (spec 8.5). */
    fun complete(
        opcode: Int,
        payload: ByteArray,
    ): Int =
        when (opcode) {
            OP_SETUP -> receiveSetup(payload)
            OP_PING -> if (payload.size > MAX_PING) AckStatus.MALFORMED else AckStatus.OK
            OP_CLOSE -> AckStatus.OK.also { env.port.lose(SessionLostCause.CLOSE_RECEIVED) }
            OP_SECURE -> secure.deliver(payload)
            else -> AckStatus.UNSUPPORTED
        }

    /**
     * The peer's SETUP was answered with [status]: OK or a refusal ends its processing, and a refusal keeps the session
     * out of OPEN (spec 8.6, Q31). The UNSUPPORTED of a later SETUP is no refusal in that sense: it is not told.
     */
    fun setupAnswered(status: Int) {
        if (!setupDone && (status == AckStatus.OK || isRefusal(status))) {
            setupDone = true
            if (isRefusal(status)) env.port.setupRefused(checkNotNull(WireStatus.fromCode(status)))
        }
    }

    /**
     * The state became ESTABLISHED: my SETUP is the first acknowledged message of channel 0 (spec 8.5). A required side
     * runs the handshake of spec 10.3 instead, and queues its SETUP when it is keyed.
     */
    fun established() {
        if (!secure.established()) queueSetup()
    }

    private fun queueSetup() {
        val payload = SetupTlv.build(env.services.config, agreement.ownNames())
        senders.submit(TxMessage(0, OP_SETUP, true, null, payload, SetupOwner()))
    }

    /** PING on channel 0 (spec 8.5): in ESTABLISHED and OPEN; WOULD_BLOCK while a SETUP or PING is in flight. */
    fun ping(): LinkResult =
        when {
            !env.session.isOpenSession -> LinkResult.NOT_OPEN
            senders.acknowledged[0].flight != null -> LinkResult.WOULD_BLOCK.also { env.canSend.blocked() }
            else -> LinkResult.OK.also { senders.submit(TxMessage(0, OP_PING, true, null, ByteArray(0), PingOwner())) }
        }

    /** The session ended: both SETUPs must happen again. */
    fun reset() {
        setupReceived = false
        setupDone = false
        acknowledged = false
    }

    private fun isRefusal(status: Int): Boolean =
        status == AckStatus.TOO_LARGE || status == AckStatus.UNSUPPORTED || status == AckStatus.MALFORMED

    private fun receiveSetup(payload: ByteArray): Int {
        val parsed = SetupTlv.parse(payload)
        val info = parsed.info
        if (info != null) {
            setupReceived = true
            agreement.apply(info)
            openIfReady()
        }
        return parsed.status
    }

    private fun openIfReady() {
        if (setupReceived && acknowledged) env.port.open(env.session.agreedNames)
    }

    /** My SETUP ended: OK, or the refusal of the peer; no completion callback (spec 8.5). */
    private inner class SetupOwner : TxOwner {
        override fun finished(
            message: TxMessage,
            outcome: Int,
        ) {
            when {
                outcome == AckStatus.OK -> {
                    acknowledged = true
                    openIfReady()
                }

                isRefusal(outcome) -> {
                    env.port.setupRefused(checkNotNull(WireStatus.fromCode(outcome)))
                }
            }
        }
    }

    /** The result of a PING: the final status mapped by spec 7.5, with call id 0 and channel 0. */
    private inner class PingOwner : TxOwner {
        override fun finished(
            message: TxMessage,
            outcome: Int,
        ) {
            val completion = LinkCompletion(0, 0, completionStatus(outcome), ByteArray(0))
            env.reporter.callback { it.onResult(completion) }
        }
    }
}

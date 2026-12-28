package dev.tpp.link.core.engine.control

import dev.tpp.link.core.engine.channel.ChannelEnv
import dev.tpp.link.core.engine.channel.ChannelSenders
import dev.tpp.link.core.engine.channel.OUTCOME_LOST
import dev.tpp.link.core.engine.channel.TxMessage
import dev.tpp.link.core.engine.channel.TxOwner
import dev.tpp.link.core.engine.security.OP_SECURE
import dev.tpp.link.core.engine.security.SecureLink
import dev.tpp.link.core.packet.AckStatus

/**
 * What channel 0 does for a required side (spec 10.3): the SECURE messages of the handshake and the SETUP that follows
 * them. The messages are acknowledged messages of channel 0, so they take the sequence numbers 0 and, for the SETUP, 1.
 */
internal class SecureControl(
    private val env: ChannelEnv,
    private val senders: ChannelSenders,
    private val queueSetup: () -> Unit,
) {
    private val link: SecureLink? get() = env.services.secure

    /** The state became ESTABLISHED: false at an off side, which queues its SETUP; true when the handshake began. */
    fun established(): Boolean {
        val secure = link
        val first = secure?.established(env.packetSize())
        if (first != null) queue(first)
        return secure != null
    }

    /** A complete SECURE message of the peer: the final status (spec 10.3). The reply and the SETUP are queued. */
    fun deliver(payload: ByteArray): Int {
        val secure = link ?: return AckStatus.UNSUPPORTED
        val answer = secure.handshake.deliver(payload)
        val reply = answer.reply
        val queued = reply == null || queue(reply)
        maybeSetup()
        return if (queued) answer.status else AckStatus.UNSUPPORTED
    }

    /** A SECURE message refused at admission (TOO_LARGE, MALFORMED) is a refusal of the handshake (spec 8.6). */
    fun refusedAtAdmission(status: Int) {
        if (status == AckStatus.TOO_LARGE || status == AckStatus.MALFORMED) link?.refuse(status)
    }

    private fun queue(payload: ByteArray): Boolean {
        val free = senders.acknowledged[0].flight == null
        if (free) senders.submit(TxMessage(0, OP_SECURE, true, null, payload, Own()))
        return free
    }

    private fun maybeSetup() {
        if (link?.wantSetup() == true) queueSetup()
    }

    /** My SECURE message ended: acknowledged, or refused; no completion callback (spec 8.5). */
    private inner class Own : TxOwner {
        override fun finished(
            message: TxMessage,
            outcome: Int,
        ) {
            if (outcome != OUTCOME_LOST) {
                link?.acked(outcome)
                maybeSetup()
            }
        }
    }
}

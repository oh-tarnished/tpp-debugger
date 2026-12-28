package dev.tpp.link.core.engine.security

import dev.tpp.link.core.CryptoFailure
import dev.tpp.link.core.LinkCrypto
import dev.tpp.link.core.packet.AckStatus

private const val BYTE_AT = 0xFF

/** What a SECURE message at completion gives: the final ACK [status] and the SECURE message to queue, if any. */
internal class Delivery(
    val status: Int,
    val reply: ByteArray? = null,
)

/**
 * The two SECURE messages (spec 10.3): the prologue, the start of the initiator, and the checks and Noise steps that
 * answer a SECURE message of the peer, in the order of the specification. All cryptography is the Noise object's and
 * through it the crypto interface's. A fault of the interface is UNSUPPORTED (spec 10.3); nothing goes out plain.
 */
internal class Handshake(
    private val link: SecureLink,
) {
    private val crypto: LinkCrypto get() = link.config.crypto
    private var noise: NoiseHandshake? = null

    /** The initiator has taken a packet of its message 1: message 2 is expected from now on. */
    var sent1 = false

    /** Wipes the Noise state. */
    fun clear() {
        noise?.clear()
        noise = null
    }

    /** Forgets the handshake of a session. */
    fun reset() {
        clear()
        sent1 = false
    }

    /** The initiator's message 1 (the own key first, then the key pair); null and no start when it cannot be made. */
    fun start(): ByteArray? {
        val keyId = link.config.keyId
        val key = lookup(keyId)
        val message = key?.let { begin(keyId, it) }
        if (message == null) link.didNotStart(if (key == null) AckStatus.UNKNOWN_ID else AckStatus.UNSUPPORTED)
        return message
    }

    /** A SECURE message arrived and was admitted: the answer (spec 10.3, 8.6). A refusal is raised here. */
    fun deliver(payload: ByteArray): Delivery {
        val unexpected = link.refused || link.keyed || (link.initiator && !sent1)
        return when {
            link.noStart -> Delivery(link.startStatus)
            unexpected -> Delivery(AckStatus.UNSUPPORTED)
            else -> check(payload).also { if (it.status != AckStatus.OK) link.refuse(it.status) }
        }
    }

    @Suppress("SwallowedException") // a fault of the library is the refusal UNSUPPORTED (spec 10.3), not an error
    private fun begin(
        keyId: Int,
        key: ByteArray,
    ): ByteArray? =
        try {
            val hs = NoiseHandshake(crypto, prologueOf(link, keyId), key)
            noise = hs
            byteArrayOf(Sizes.SUITE.toByte(), keyId.toByte()) + hs.writeFirst(LinkCrypto.EMPTY)
        } catch (e: CryptoFailure) {
            clear()
            null
        } finally {
            crypto.wipe(key)
        }

    private fun lookup(keyId: Int): ByteArray? {
        val key = link.config.keys.keyFor(keyId)
        return if (key != null && key.size == Sizes.KEY) key else null
    }

    @Suppress("SwallowedException") // a fault of the library is the answer UNSUPPORTED (spec 10.3), not an error
    private fun check(payload: ByteArray): Delivery =
        try {
            when {
                payload.size < Sizes.SECURE_HEAD -> Delivery(AckStatus.MALFORMED)
                payload[0].toInt() != Sizes.SUITE -> Delivery(AckStatus.UNSUPPORTED)
                link.initiator -> initiatorReads(payload)
                else -> responderReads(payload)
            }
        } catch (e: CryptoFailure) {
            Delivery(AckStatus.UNSUPPORTED)
        }

    private fun initiatorReads(payload: ByteArray): Delivery =
        when {
            (payload[1].toInt() and BYTE_AT) != link.config.keyId -> {
                Delivery(AckStatus.UNKNOWN_ID)
            }

            payload.size != Sizes.SECURE_PAYLOAD -> {
                Delivery(AckStatus.MALFORMED)
            }

            else -> {
                val hs = noise
                val read = hs?.readSecond(body(payload))
                if (hs == null || read == null) {
                    Delivery(AckStatus.AUTH)
                } else {
                    val keys = hs.split()
                    link.channel.install(keys.first, keys.second)
                    noise = null
                    Delivery(AckStatus.OK)
                }
            }
        }

    private fun responderReads(payload: ByteArray): Delivery {
        val keyId = payload[1].toInt() and BYTE_AT
        val key = lookup(keyId)
        return when {
            key == null -> {
                Delivery(AckStatus.UNKNOWN_ID)
            }

            payload.size != Sizes.SECURE_PAYLOAD -> {
                crypto.wipe(key)
                Delivery(AckStatus.MALFORMED)
            }

            else -> {
                answerFirst(keyId, key, body(payload))
            }
        }
    }

    private fun answerFirst(
        keyId: Int,
        key: ByteArray,
        message: ByteArray,
    ): Delivery {
        val hs = NoiseHandshake(crypto, prologueOf(link, keyId), key)
        crypto.wipe(key)
        noise = hs
        val read = hs.readFirst(message)
        val second = if (read == null) null else hs.writeSecond(LinkCrypto.EMPTY)
        return if (second == null) {
            Delivery(AckStatus.AUTH)
        } else {
            val keys = hs.split()
            link.channel.install(keys.second, keys.first)
            noise = null
            Delivery(AckStatus.OK, byteArrayOf(Sizes.SUITE.toByte(), keyId.toByte()) + second)
        }
    }
}

private fun body(payload: ByteArray): ByteArray = payload.copyOfRange(Sizes.SECURE_HEAD, payload.size)

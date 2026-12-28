package dev.tpp.link.core.engine.security

import dev.tpp.link.core.KeyPair
import dev.tpp.link.core.LinkCrypto

private val PROTOCOL_NAME = "Noise_NNpsk0_25519_ChaChaPoly_SHA256".toByteArray(Charsets.US_ASCII)

/** The two transport keys that Split gives: [first] for the initiator's packets, [second] for the responder's. */
internal class SplitKeys(
    val first: ByteArray,
    val second: ByteArray,
)

/**
 * The handshake of Noise_NNpsk0_25519_ChaChaPoly_SHA256 (spec 10.1): "-> psk, e" then "<- e, ee", the payloads
 * given by the caller (empty in Link). It is called in the order of its role: the initiator [writeFirst] then
 * [readSecond]; the responder [readFirst] then [writeSecond]; then [split]. Every read returns null when the
 * handshake fails (a failed tag), and so do [writeSecond] and [readSecond] when the X25519 value is rejected or
 * the result is 32 zero bytes (spec 10.3). A fault of the library is a CryptoFailure. The key pair comes from the
 * crypto interface at the moment it is needed (spec 10.4). After a failure the object is not used again.
 */
internal class NoiseHandshake(
    private val crypto: LinkCrypto,
    prologue: ByteArray,
    psk: ByteArray,
) {
    private val state = NoiseSymmetric(crypto, PROTOCOL_NAME)
    private var ephemeral: KeyPair? = null
    private var remote: ByteArray? = null
    private var preShared: ByteArray? = psk.copyOf()

    init {
        state.mixHash(prologue)
    }

    /** The handshake hash h; it is complete after the second message. */
    val handshakeHash: ByteArray get() = state.hash

    /** Initiator, message 1: psk, then e. The message is e (32 bytes) and the sealed payload. */
    fun writeFirst(payload: ByteArray): ByteArray {
        mixPreShared()
        val pair = crypto.generateKeyPair()
        ephemeral = pair
        state.mixHash(pair.publicKey)
        state.mixKey(pair.publicKey)
        return pair.publicKey + state.encryptAndHash(payload)
    }

    /** Responder, message 1: psk, then re; the payload, or null when the tag does not verify. */
    fun readFirst(message: ByteArray): ByteArray? {
        mixPreShared()
        val re = message.copyOfRange(0, Sizes.KEY)
        remote = re
        state.mixHash(re)
        state.mixKey(re)
        return state.decryptAndHash(message.copyOfRange(Sizes.KEY, message.size))
    }

    /** Responder, message 2: e, then ee; null when the X25519 value is rejected or the result is all zero. */
    fun writeSecond(payload: ByteArray): ByteArray? {
        val pair = crypto.generateKeyPair()
        ephemeral = pair
        state.mixHash(pair.publicKey)
        state.mixKey(pair.publicKey)
        val shared = agree() ?: return null
        state.mixKey(shared)
        crypto.wipe(shared)
        return pair.publicKey + state.encryptAndHash(payload)
    }

    /** Initiator, message 2: re, then ee; the payload, or null on a failed tag, a rejected or an all-zero value. */
    fun readSecond(message: ByteArray): ByteArray? {
        val re = message.copyOfRange(0, Sizes.KEY)
        remote = re
        state.mixHash(re)
        state.mixKey(re)
        val shared = agree() ?: return null
        state.mixKey(shared)
        crypto.wipe(shared)
        return state.decryptAndHash(message.copyOfRange(Sizes.KEY, message.size))
    }

    /** Split (after the second message): the transport keys; the handshake state is wiped. */
    fun split(): SplitKeys {
        val keys = state.split()
        clear()
        return SplitKeys(keys.first, keys.second)
    }

    /** Wipes what the handshake holds: the private value, the chaining key, the cipher key, the pre-shared key. */
    fun clear() {
        state.clear()
        ephemeral?.let { crypto.wipe(it.privateKey) }
        ephemeral = null
        preShared?.let { crypto.wipe(it) }
        preShared = null
    }

    private fun mixPreShared() {
        val psk = checkNotNull(preShared) { "the pre-shared key was used already" }
        state.mixKeyAndHash(psk)
        crypto.wipe(psk)
        preShared = null
    }

    /** DH(e, re), or null when the library rejects re or the result is 32 zero bytes (spec 10.3). */
    private fun agree(): ByteArray? {
        val own = checkNotNull(ephemeral) { "no ephemeral key yet" }
        val shared = crypto.dh(own.privateKey, checkNotNull(remote) { "no remote value yet" })
        val zero = shared != null && crypto.equal(shared, ByteArray(Sizes.KEY))
        if (zero) crypto.wipe(checkNotNull(shared))
        return if (zero) null else shared
    }
}

package dev.tpp.link.core.engine.security

import dev.tpp.link.core.LinkCrypto

private const val THREE = 3

/**
 * The symmetric state of Noise (sections 5.1 to 5.2) with the cipher state of section 5.1 inside it: the hash h,
 * the chaining key ck, the cipher key k (none until the first MixKey) and the counter n. Written from the Noise
 * specification, revision 34; a failed tag is reported by null, a fault of the library by CryptoFailure.
 */
internal class NoiseSymmetric(
    private val crypto: LinkCrypto,
    protocolName: ByteArray,
) {
    /** The handshake hash h. */
    var hash: ByteArray =
        if (protocolName.size <= Sizes.KEY) protocolName.copyOf(Sizes.KEY) else crypto.sha256(protocolName)
        private set
    private var chainingKey: ByteArray = hash.copyOf()
    private var key: ByteArray? = null
    private var counter = 0L

    /** MixHash: h = HASH(h || data). */
    fun mixHash(data: ByteArray) {
        hash = crypto.sha256(hash, data)
    }

    /** MixKey: ck and the new cipher key from HKDF(ck, input, 2); n restarts at 0. */
    fun mixKey(input: ByteArray) {
        val out = Hkdf.derive(crypto, chainingKey, input, 2)
        chainingKey = out[0]
        setKey(out[1])
    }

    /** MixKeyAndHash: ck, a value for h and the new cipher key from HKDF(ck, input, 3); n restarts at 0. */
    fun mixKeyAndHash(input: ByteArray) {
        val out = Hkdf.derive(crypto, chainingKey, input, THREE)
        chainingKey = out[0]
        mixHash(out[1])
        crypto.wipe(out[1])
        setKey(out[2])
    }

    /** EncryptAndHash: the plain text sealed with h as associated data (no key yet: unchanged), then MixHash. */
    fun encryptAndHash(plain: ByteArray): ByteArray {
        val current = key
        val cipher = if (current == null) plain.copyOf() else crypto.seal(current, nonceOf(counter++), hash, plain)
        mixHash(cipher)
        return cipher
    }

    /** DecryptAndHash: the plain text, or null when the tag does not verify (n is not advanced, then). */
    fun decryptAndHash(cipher: ByteArray): ByteArray? {
        val current = key
        val plain = if (current == null) cipher.copyOf() else crypto.open(current, nonceOf(counter), hash, cipher)
        if (plain != null) {
            if (current != null) counter++
            mixHash(cipher)
        }
        return plain
    }

    /** Split: the two transport keys, the first for the initiator's packets, from HKDF(ck, empty, 2). */
    fun split(): Pair<ByteArray, ByteArray> {
        val out = Hkdf.derive(crypto, chainingKey, ByteArray(0), 2)
        return out[0] to out[1]
    }

    /** Wipes the chaining key and the cipher key. */
    fun clear() {
        crypto.wipe(chainingKey)
        key?.let { crypto.wipe(it) }
        key = null
    }

    private fun setKey(next: ByteArray) {
        key?.let { crypto.wipe(it) }
        key = next
        counter = 0
    }
}

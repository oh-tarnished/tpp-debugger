package dev.tpp.link.adapters.jca

import dev.tpp.link.core.CryptoFailure
import dev.tpp.link.core.KeyPair
import dev.tpp.link.core.LinkCrypto
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private const val VALUE_BYTES = 32

/**
 * [LinkCrypto] over the JCA: X25519 through KeyAgreement "X25519" and KeyFactory "XDH", ChaCha20-Poly1305 through
 * Cipher, SHA-256 through MessageDigest, HMAC-SHA-256 through Mac "HmacSHA256", random bytes through [SecureRandom].
 *
 * The JDK has X25519 and ChaCha20-Poly1305 from 11; Android (Conscrypt) has them from API 33 and 28 (both from memory,
 * to be checked). [create] makes one operation of each algorithm and throws [CryptoUnavailable] naming the first that
 * is missing, so an application on a platform without one cannot enable security: there is no fallback to another
 * algorithm and none to a plain session.
 *
 * This design needs an independent review before a product relies on it (spec section 10). On a managed runtime
 * [wipe] is best effort: the runtime may hold other copies of a value.
 */
public class JcaLinkCrypto private constructor(
    private val random: SecureRandom,
) : LinkCrypto {
    override fun generateKeyPair(): KeyPair {
        val private = ByteArray(VALUE_BYTES)
        try {
            random.nextBytes(private)
        } catch (e: IllegalStateException) {
            throw CryptoFailure("no random bytes", e)
        }
        val public = X25519Jca.agree(private, X25519Jca.basePoint) ?: throw CryptoFailure("X25519 of the base point")
        return KeyPair(private, public)
    }

    override fun dh(
        privateKey: ByteArray,
        peerPublic: ByteArray,
    ): ByteArray? = X25519Jca.agree(privateKey, peerPublic)

    override fun sha256(
        a: ByteArray,
        b: ByteArray,
    ): ByteArray = digest().also { it.update(a) }.digest(b)

    override fun hmacSha256(
        key: ByteArray,
        a: ByteArray,
        b: ByteArray,
    ): ByteArray {
        // HMAC pads a short key with zero bytes, so one zero byte is the empty key (RFC 2104); SecretKeySpec refuses []
        val spec = SecretKeySpec(if (key.isEmpty()) ByteArray(1) else key, MAC)
        return try {
            val mac = Mac.getInstance(MAC)
            mac.init(spec)
            mac.update(a)
            mac.doFinal(b)
        } catch (e: GeneralSecurityException) {
            throw CryptoFailure("HMAC-SHA-256 failed", e)
        }
    }

    override fun seal(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        plain: ByteArray,
    ): ByteArray = AeadJca.seal(key, nonce, aad, plain)

    override fun open(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        sealed: ByteArray,
    ): ByteArray? = AeadJca.open(key, nonce, aad, sealed)

    override fun equal(
        a: ByteArray,
        b: ByteArray,
    ): Boolean = MessageDigest.isEqual(a, b)

    override fun wipe(buffer: ByteArray) {
        buffer.fill(0)
    }

    /** Makes the provider. */
    public companion object {
        private const val MAC = "HmacSHA256"

        /**
         * A provider over the platform's JCA, with [random] as the source of the key pairs (a [SecureRandom] by
         * default). Throws [CryptoUnavailable] when an algorithm is missing.
         */
        public fun create(random: SecureRandom = SecureRandom()): JcaLinkCrypto {
            try {
                digest()
                Mac.getInstance(MAC)
                X25519Jca.check()
                AeadJca.check()
            } catch (e: GeneralSecurityException) {
                throw CryptoUnavailable("a digest or a MAC", e)
            } catch (e: LinkageError) {
                throw CryptoUnavailable("a class of the JCA that the platform lacks", e)
            }
            return JcaLinkCrypto(random)
        }

        private fun digest(): MessageDigest = MessageDigest.getInstance("SHA-256")
    }
}

package dev.tpp.link.adapters.jca

import dev.tpp.link.core.CryptoFailure
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val KEY_BYTES = 32
private const val NONCE_BYTES = 12
private const val TAG_BYTES = 16

/**
 * ChaCha20-Poly1305 (RFC 8439) through the JCA. The JDK names the cipher "ChaCha20-Poly1305"; Conscrypt (Android) names
 * it "ChaCha20/Poly1305/NoPadding" (from memory). Both are one algorithm; no other is tried. A new Cipher is made for
 * each operation: the JDK refuses two encryptions with one key and nonce on one object.
 */
internal object AeadJca {
    private val names = listOf("ChaCha20-Poly1305", "ChaCha20/Poly1305/NoPadding")
    private val chosen: String by lazy { find() }

    /** Makes one seal and one open, so that a platform without the cipher fails here and not in a session. */
    fun check() {
        val key = ByteArray(KEY_BYTES)
        val nonce = ByteArray(NONCE_BYTES)
        try {
            val sealed = seal(key, nonce, ByteArray(0), ByteArray(1))
            val opened = open(key, nonce, ByteArray(0), sealed)
            if (opened == null) throw CryptoUnavailable("Cipher ChaCha20-Poly1305", null)
        } catch (e: CryptoFailure) {
            throw CryptoUnavailable("Cipher ChaCha20-Poly1305", e)
        }
    }

    /** The ciphertext of [plain] followed by the tag. */
    fun seal(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        plain: ByteArray,
    ): ByteArray = run(Cipher.ENCRYPT_MODE, key, nonce, aad, plain) ?: throw CryptoFailure("seal gave no output")

    /** The plain text of [sealed], null when the tag fails. */
    fun open(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        sealed: ByteArray,
    ): ByteArray? {
        if (sealed.size < TAG_BYTES) return null
        return run(Cipher.DECRYPT_MODE, key, nonce, aad, sealed)
    }

    @Suppress("SwallowedException") // a failed tag is the documented result null, not an error
    private fun run(
        mode: Int,
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        input: ByteArray,
    ): ByteArray? {
        if (key.size != KEY_BYTES || nonce.size != NONCE_BYTES) throw CryptoFailure("key not 32 or nonce not 12 bytes")
        return try {
            val cipher = Cipher.getInstance(chosen)
            cipher.init(mode, SecretKeySpec(key, "ChaCha20"), IvParameterSpec(nonce))
            if (aad.isNotEmpty()) cipher.updateAAD(aad)
            cipher.doFinal(input)
        } catch (e: AEADBadTagException) {
            null // the tag does not verify
        } catch (e: GeneralSecurityException) {
            throw CryptoFailure("ChaCha20-Poly1305 failed", e)
        }
    }

    private fun find(): String {
        var last: Throwable? = null
        for (name in names) {
            try {
                Cipher.getInstance(name)
                return name
            } catch (e: GeneralSecurityException) {
                last = e
            }
        }
        throw CryptoUnavailable("Cipher ChaCha20-Poly1305", last)
    }
}

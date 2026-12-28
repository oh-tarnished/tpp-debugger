package dev.tpp.link.adapters.jca

import dev.tpp.link.core.CryptoFailure
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyFactory
import java.security.spec.NamedParameterSpec
import java.security.spec.XECPrivateKeySpec
import java.security.spec.XECPublicKeySpec
import javax.crypto.KeyAgreement

private const val VALUE_BYTES = 32
private const val TOP_BIT_MASK = 0x7F
private const val BASE_POINT = 9

/** X25519 (RFC 7748) through the JCA: KeyAgreement "X25519" with keys made by KeyFactory "XDH". */
internal object X25519Jca {
    /** The base point u = 9 as 32 little-endian bytes. */
    val basePoint: ByteArray = ByteArray(VALUE_BYTES).also { it[0] = BASE_POINT.toByte() }

    /** The names that [check] asks the platform for. */
    const val AGREEMENT = "KeyAgreement X25519"
    const val FACTORY = "KeyFactory XDH (the keys of X25519)"

    /** Makes one agreement with the base point, so that a platform without X25519 fails here and not in a handshake. */
    fun check() {
        try {
            KeyFactory.getInstance("XDH")
        } catch (e: GeneralSecurityException) {
            missing(FACTORY, e)
        }
        try {
            KeyAgreement.getInstance("X25519")
            if (agree(ByteArray(VALUE_BYTES).also { it[0] = 1 }, basePoint) == null) missing(AGREEMENT, null)
        } catch (e: GeneralSecurityException) {
            missing(AGREEMENT, e)
        } catch (e: IllegalArgumentException) {
            missing(AGREEMENT, e)
        }
    }

    private fun missing(
        what: String,
        cause: Throwable?,
    ): Nothing = throw CryptoUnavailable(what, cause)

    private fun failed(cause: Throwable): Nothing = throw CryptoFailure("X25519 failed", cause)

    /** X25519([scalar], [point]): 32 bytes, null when the library rejects the point, [CryptoFailure] on a fault. */
    @Suppress("SwallowedException") // a rejected point is the documented result null, not an error
    fun agree(
        scalar: ByteArray,
        point: ByteArray,
    ): ByteArray? {
        if (scalar.size != VALUE_BYTES || point.size != VALUE_BYTES) throw CryptoFailure("an X25519 value is not 32")
        val agreement =
            try {
                val factory = KeyFactory.getInstance("XDH")
                val spec = NamedParameterSpec.X25519
                val private = factory.generatePrivate(XECPrivateKeySpec(spec, scalar.copyOf()))
                val public = factory.generatePublic(XECPublicKeySpec(spec, decodeU(point)))
                KeyAgreement.getInstance("X25519").also {
                    it.init(private)
                    it.doPhase(public, true)
                }
            } catch (e: InvalidKeyException) {
                return null // a point of small order, or another value that the library rejects
            } catch (e: GeneralSecurityException) {
                failed(e)
            }
        return try {
            agreement.generateSecret()
        } catch (e: InvalidKeyException) {
            null
        } catch (e: IllegalStateException) {
            failed(e)
        }
    }

    /** RFC 7748 section 5: the u coordinate is little-endian and the most significant bit is masked. */
    private fun decodeU(point: ByteArray): BigInteger {
        val big = ByteArray(VALUE_BYTES) { point[VALUE_BYTES - 1 - it] }
        big[0] = (big[0].toInt() and TOP_BIT_MASK).toByte()
        return BigInteger(1, big)
    }
}

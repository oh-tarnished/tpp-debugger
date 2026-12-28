package dev.tpp.updates.adapters.jca

import dev.tpp.updates.core.AlgorithmUnavailable
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.PublicKey
import java.security.spec.EdECPoint
import java.security.spec.EdECPublicKeySpec
import java.security.spec.NamedParameterSpec

internal const val ED25519 = "Ed25519"
private const val KEY_BYTES = 32
private const val SIGN_BIT = 0x80
private const val LOW_BITS = 0x7F

/** Raw Ed25519 public keys (RFC 8032 section 5.1.2) as JCA keys. */
internal object Ed25519Keys {
    /** The key of 32 raw bytes: y little endian, the top bit of the last byte is the parity of x. */
    fun publicKey(raw: ByteArray): PublicKey {
        require(raw.size == KEY_BYTES) { "an Ed25519 public key is 32 bytes, not ${raw.size}" }
        val reversed = raw.reversedArray()
        val xOdd = reversed[0].toInt() and SIGN_BIT != 0
        reversed[0] = (reversed[0].toInt() and LOW_BITS).toByte()
        val spec = EdECPublicKeySpec(NamedParameterSpec.ED25519, EdECPoint(xOdd, BigInteger(1, reversed)))
        return try {
            KeyFactory.getInstance(ED25519).generatePublic(spec)
        } catch (e: GeneralSecurityException) {
            throw AlgorithmUnavailable(ED25519, e)
        }
    }
}

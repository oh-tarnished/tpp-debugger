package dev.tpp.updates.adapters.jca

import dev.tpp.updates.core.AlgorithmUnavailable
import dev.tpp.updates.core.Sha256
import dev.tpp.updates.core.SignatureVerifier
import dev.tpp.updates.core.VerifyResult
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature

private const val SIG_ED25519 = 1
private const val SIGNATURE_BYTES = 64

/**
 * The one provider of the interfaces of updates, over the JCA: SHA-256 through `MessageDigest`, and Ed25519 through
 * `Signature` "Ed25519" with the raw 32-byte public keys that the application passes (RFC 8032 section 5.1).
 *
 * Ed25519 is the TEST algorithm of the design (plan.md Q1): no production signing scheme is chosen, and this class
 * holds
 * no key of its own and makes none. The algorithm 2 (ECDSA P-256) is not provided: [verify] answers
 * [VerifyResult.UNSUPPORTED_ALGORITHM] for it, never a pass.
 *
 * Which platforms have it (from memory, not checked here): the JDK has Ed25519 from JDK 15 (JEP 339); Android, from API
 * 33 (Android 13). [create] fails with [AlgorithmUnavailable] where it is missing.
 */
public class JcaCrypto private constructor(
    private val keys: Map<Long, PublicKey>,
) : Sha256,
    SignatureVerifier {
    override fun hash(): Sha256.Hash {
        val digest = MessageDigest.getInstance("SHA-256")
        return object : Sha256.Hash {
            override fun update(
                data: ByteArray,
                offset: Int,
                length: Int,
            ) = digest.update(data, offset, length)

            override fun finish(): ByteArray = digest.digest()
        }
    }

    override fun supports(alg: Int): Boolean = alg == SIG_ED25519

    override fun verify(
        alg: Int,
        keyId: Long,
        message: ByteArray,
        signature: ByteArray,
    ): VerifyResult {
        val key = keys[keyId]
        return when {
            alg != SIG_ED25519 -> VerifyResult.UNSUPPORTED_ALGORITHM
            key == null -> VerifyResult.UNKNOWN_KEY
            signature.size != SIGNATURE_BYTES -> VerifyResult.INVALID
            else -> if (check(key, message, signature)) VerifyResult.VALID else VerifyResult.INVALID
        }
    }

    private fun check(
        key: PublicKey,
        message: ByteArray,
        signature: ByteArray,
    ): Boolean =
        try {
            Signature.getInstance(ED25519).run {
                initVerify(key)
                update(message)
                verify(signature)
            }
        } catch (ignored: GeneralSecurityException) {
            false // a signature that the library refuses is not a valid one
        }

    /** Making the provider. */
    public companion object {
        /**
         * A provider with the Ed25519 public keys `keyId -> 32 raw bytes` of the application.
         *
         * @throws AlgorithmUnavailable when the platform has no SHA-256 or no Ed25519
         * @throws IllegalArgumentException when a key is not 32 bytes or is not a point of the curve
         */
        public fun create(keys: Map<Long, ByteArray> = emptyMap()): JcaCrypto {
            try {
                MessageDigest.getInstance("SHA-256")
            } catch (e: GeneralSecurityException) {
                throw AlgorithmUnavailable("SHA-256", e)
            }
            return JcaCrypto(keys.mapValues { (_, raw) -> Ed25519Keys.publicKey(raw) })
        }
    }
}

package dev.tpp.updates.core

/**
 * SHA-256, supplied by the application: the digest of an image, and the bucket of the rollout. Nothing in updates
 * computes a hash itself.
 */
public interface Sha256 {
    /** A new, empty computation. */
    public fun hash(): Hash

    /** One computation of SHA-256 over the bytes that [update] receives. */
    public interface Hash {
        /** Adds [length] bytes of [data] from [offset]. */
        public fun update(
            data: ByteArray,
            offset: Int,
            length: Int,
        )

        /** The 32 bytes of the digest; the computation is over. */
        public fun finish(): ByteArray
    }
}

/** The SHA-256 of [data], in one call. */
public fun Sha256.digest(data: ByteArray): ByteArray = hash().also { it.update(data, 0, data.size) }.finish()

/** What a [SignatureVerifier] answers. A missing algorithm or key is a named result and never a pass. */
public enum class VerifyResult {
    /** The signature verifies over the message under the key. */
    VALID,

    /** The key is known and the signature does not verify (a signature of the wrong length is one). */
    INVALID,

    /** The application has no public key for the key id. */
    UNKNOWN_KEY,

    /** The platform or the application does not provide the algorithm. */
    UNSUPPORTED_ALGORITHM,
}

/**
 * The signature check of a manifest, supplied by the application (manifest.md section 3, step 6). The application
 * owns the keys and the
 * algorithms; updates holds no key, creates none, and has no scheme of its own.
 */
public interface SignatureVerifier {
    /** True when [alg] (the sig_alg of a manifest) is one this verifier can check. */
    public fun supports(alg: Int): Boolean

    /**
     * Checks [signature] over [message] with the algorithm [alg] and the public key named by [keyId]. The key is
     * looked up first: an unknown key is
     * [VerifyResult.UNKNOWN_KEY] whatever the signature is.
     */
    public fun verify(
        alg: Int,
        keyId: Long,
        message: ByteArray,
        signature: ByteArray,
    ): VerifyResult
}

/**
 * The platform does not provide [algorithm]; thrown when a provider is made, so that a missing algorithm is found at
 * start.
 */
public class AlgorithmUnavailable(
    public val algorithm: String,
    cause: Throwable? = null,
) : Exception("the platform has no $algorithm", cause)

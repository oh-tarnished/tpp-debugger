package dev.tpp.link.core

/**
 * The X25519 key pair of one handshake (RFC 7748).
 *
 * @property privateKey the private value, 32 bytes
 * @property publicKey the public value, 32 bytes: X25519(private, 9)
 */
public class KeyPair(
    public val privateKey: ByteArray,
    public val publicKey: ByteArray,
)

/**
 * A fault of the crypto library that is neither a failed tag nor a rejected X25519 value: the random source gives no
 * bytes, the library reports an internal error, a length is wrong. Link treats it as spec section 10.3 says
 * ("Failure of the crypto interface"): a refusal of the handshake or a lost session, never a plain packet.
 */
public class CryptoFailure(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * The cryptographic primitives that Link's protection (spec section 10) needs, supplied by the application. Link writes
 * no cryptography: every call below is made to a maintained library behind this interface (for the JVM and Android
 * there is a provider over the JCA in `//link/adapters/jca`).
 *
 * The functions are called from inside the entry points of the link, one at a time, and must not call back into the
 * link. A function that fails for a reason other than the documented result throws [CryptoFailure].
 *
 * This design needs an independent review before a product relies on it (spec section 10). Nothing here has had one.
 */
public interface LinkCrypto {
    /**
     * A fresh X25519 key pair: the private value from the platform's cryptographic random generator, the public value
     * X25519(private, 9). It is the only place where randomness enters; a test harness returns fixed pairs.
     */
    public fun generateKeyPair(): KeyPair

    /**
     * X25519(privateKey, peerPublic) (RFC 7748): 32 bytes, or null when the library rejects the peer's value. A
     * library may return the all-zero value for a low-order point; Link rejects that itself.
     */
    public fun dh(
        privateKey: ByteArray,
        peerPublic: ByteArray,
    ): ByteArray?

    /** SHA-256 of [a] followed by [b]; either may be empty. */
    public fun sha256(
        a: ByteArray,
        b: ByteArray = EMPTY,
    ): ByteArray

    /** HMAC-SHA-256 (RFC 2104) of [a] followed by [b] under [key] of any length; either part may be empty. */
    public fun hmacSha256(
        key: ByteArray,
        a: ByteArray,
        b: ByteArray = EMPTY,
    ): ByteArray

    /**
     * ChaCha20-Poly1305 encryption (RFC 8439) with the 12-byte [nonce] and the associated data [aad]: the ciphertext of
     * [plain] followed by the 16-byte tag.
     */
    public fun seal(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        plain: ByteArray,
    ): ByteArray

    /**
     * ChaCha20-Poly1305 decryption: the plain text of [sealed] (ciphertext then tag), or null when the tag does not
     * verify.
     */
    public fun open(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        sealed: ByteArray,
    ): ByteArray?

    /** Constant-time comparison: true when [a] and [b] have the same length and the same bytes. */
    public fun equal(
        a: ByteArray,
        b: ByteArray,
    ): Boolean

    /** Overwrites [buffer] with zeros in a way that the compiler cannot drop (best effort on a managed runtime). */
    public fun wipe(buffer: ByteArray)

    /** Shared values of the interface. */
    public companion object {
        /** The empty byte string. */
        public val EMPTY: ByteArray = ByteArray(0)
    }
}

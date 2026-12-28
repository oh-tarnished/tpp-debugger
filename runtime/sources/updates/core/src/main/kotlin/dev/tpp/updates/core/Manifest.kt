package dev.tpp.updates.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val SIZE = 108
private const val SIGNATURE_SIZE = 64
private const val DIGEST_SIZE = 32
private const val ID_SIZE = 16
private const val MAGIC = 0x545050554D4E4631L // the ASCII text TPPUMNF1
private const val U32 = 0xFFFFFFFFL
private const val BYTE = 0xFF
private const val BYTE_BITS = 8
private const val MAGIC_BYTES = 8

// The offsets of manifest.md section 1.
private const val AT_LAYOUT = 8
private const val AT_DIGEST_ALG = 9
private const val AT_SIG_ALG = 10
private const val AT_TARGET = 11
private const val AT_IMAGE_SIZE = 12
private const val AT_IMAGE_DIGEST = 16
private const val AT_VERSION = 48
private const val AT_MIN_CURRENT = 56
private const val AT_SECURITY = 64
private const val AT_HW_MASK = 68
private const val AT_PRODUCT = 72
private const val AT_AUDIENCE = 88
private const val AT_FLAGS = 104

/**
 * The signed body of a release, 108 bytes, little endian (manifest.md section 1). It is the one thing that a
 * device trusts about a release.
 *
 * [encode] and [decode] are exact inverses on any 108 bytes; whether a body is acceptable is a separate question
 * ([structure], and [ManifestChecks]). The byte-string fields are compared by content, not by reference.
 *
 * @property magic the 8 bytes TPPUMNF1 read as one big endian number; it is also the domain separation of the signature
 * @property layout 1
 * @property digestAlg 1 = SHA-256
 * @property sigAlg 1 = Ed25519 (the test algorithm), 2 = ECDSA P-256 with SHA-256
 * @property target the image index, 0 in v1
 * @property imageSize bytes of the image, 1 to the capacity of the slot
 * @property imageDigest SHA-256 of the image, 32 bytes
 * @property version the version of the image
 * @property minCurrentVersion the running version must be at least this; zero means no minimum
 * @property securityVersion the rollback counter
 * @property hwMask bit n set means hardware revision n may take this image
 * @property productId 16 bytes
 * @property audience 16 bytes, all zero for any device
 * @property flags 0 in v1; a set bit is BAD_MANIFEST
 */
public data class Manifest(
    public val magic: Long = MAGIC,
    public val layout: Int = 1,
    public val digestAlg: Int = 1,
    public val sigAlg: Int = 1,
    public val target: Int = 0,
    public val imageSize: Long,
    public val imageDigest: ByteArray,
    public val version: Version,
    public val minCurrentVersion: Version = Version.ZERO,
    public val securityVersion: Long = 0,
    public val hwMask: Long = U32,
    public val productId: ByteArray,
    public val audience: ByteArray = ByteArray(ID_SIZE),
    public val flags: Long = 0,
) {
    /** The 108 bytes of the body. */
    public fun encode(): ByteArray {
        require(imageDigest.size == DIGEST_SIZE && productId.size == ID_SIZE && audience.size == ID_SIZE) {
            "a byte string has the wrong length"
        }
        val b = ByteBuffer.allocate(SIZE).order(ByteOrder.LITTLE_ENDIAN)
        for (i in MAGIC_BYTES - 1 downTo 0) b.put((magic shr (BYTE_BITS * i)).toByte())
        b.position(AT_LAYOUT)
        b
            .put(layout.toByte())
            .put(digestAlg.toByte())
            .put(sigAlg.toByte())
            .put(target.toByte())
        b
            .putInt(imageSize.toInt())
            .put(imageDigest)
            .put(version.toBytes())
            .put(minCurrentVersion.toBytes())
        b
            .putInt(securityVersion.toInt())
            .putInt(hwMask.toInt())
            .put(productId)
            .put(audience)
            .putInt(flags.toInt())
        return b.array()
    }

    /**
     * The reason of step 2 of manifest.md section 3 when the body is not one that a device takes: a wrong magic or
     * layout, a set flag bit, a size of zero. Null when the body is well formed (the length is the caller's: a body
     * of another length has no [Manifest]).
     */
    public fun structure(): UpdateReason? {
        val known = magic == MAGIC && layout == 1
        return if (known && flags == 0L && imageSize != 0L) null else UpdateReason.BAD_MANIFEST
    }

    override fun equals(other: Any?): Boolean = other is Manifest && encode().contentEquals(other.encode())

    override fun hashCode(): Int = encode().contentHashCode()

    /** Reading a body. */
    public companion object {
        /** The size of the body: 108 bytes. */
        public const val BODY_SIZE: Int = SIZE

        /** The size of the signature in v1: 64 bytes. */
        public const val SIGNATURE_BYTES: Int = SIGNATURE_SIZE

        /**
         * The fields of [body], whether or not a device would take them; [IllegalArgumentException] unless it is 108
         * bytes.
         */
        public fun decode(body: ByteArray): Manifest {
            require(body.size == SIZE) { "a manifest body is $SIZE bytes, not ${body.size}" }
            val b = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
            var magic = 0L
            for (i in 0 until MAGIC_BYTES) magic = (magic shl BYTE_BITS) or (body[i].toLong() and BYTE.toLong())
            return Manifest(
                magic = magic,
                layout = body[AT_LAYOUT].toInt() and BYTE,
                digestAlg = body[AT_DIGEST_ALG].toInt() and BYTE,
                sigAlg = body[AT_SIG_ALG].toInt() and BYTE,
                target = body[AT_TARGET].toInt() and BYTE,
                imageSize = b.getInt(AT_IMAGE_SIZE).toLong() and U32,
                imageDigest = body.copyOfRange(AT_IMAGE_DIGEST, AT_IMAGE_DIGEST + DIGEST_SIZE),
                version = Version.fromBytes(body, AT_VERSION),
                minCurrentVersion = Version.fromBytes(body, AT_MIN_CURRENT),
                securityVersion = b.getInt(AT_SECURITY).toLong() and U32,
                hwMask = b.getInt(AT_HW_MASK).toLong() and U32,
                productId = body.copyOfRange(AT_PRODUCT, AT_PRODUCT + ID_SIZE),
                audience = body.copyOfRange(AT_AUDIENCE, AT_AUDIENCE + ID_SIZE),
                flags = b.getInt(AT_FLAGS).toLong() and U32,
            )
        }
    }
}

/**
 * What an updater carries to a device: the [body] as signed (never re-encoded), the [keyId] that names the public
 * key, and the [signature].
 *
 * @property body the 108 bytes of a [Manifest]
 * @property keyId which of the application's public keys verifies the signature; outside the signed bytes
 * @property signature 64 bytes in v1 (a signature of another length is carried as it is and fails the check)
 */
public class SignedManifest(
    public val body: ByteArray,
    public val keyId: Long,
    public val signature: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        other is SignedManifest &&
            keyId == other.keyId &&
            body.contentEquals(other.body) &&
            signature.contentEquals(other.signature)

    override fun hashCode(): Int = body.contentHashCode() * 31 + keyId.hashCode()
}

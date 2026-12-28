package dev.tpp.updates

import dev.tpp.updates.adapters.jca.JcaCrypto
import dev.tpp.updates.core.Manifest
import dev.tpp.updates.core.MemoryImage
import dev.tpp.updates.core.SignedManifest
import dev.tpp.updates.core.Version
import dev.tpp.updates.core.digest
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec

/** The key id of the RFC 8032 TEST 1 key in the vector files of this repository. */
internal const val KEY_ID = 4294967280L

private const val TEST1_PUBLIC = "D75A980182B10AB7D54BFED3C964073A0EE172F3DAA62325AF021A68F707511A"
private const val TEST1_SEED = "9D61B19DEFFD5A60BA844AF492EC2CC44449C5697B326919703BAC031CAE7F60"
private const val PKCS8_PREFIX = "302E020100300506032B657004220420"

/** The product id of the test device. */
internal val PRODUCT = ByteArray(16) { (it + 1).toByte() }

/** The old and the new version of the tests. */
internal val V1 = Version(1, 0, 0, 1)

/** The version that the tests offer. */
internal val V2 = Version(1, 1, 0, 2)

private fun unhex(text: String): ByteArray =
    java.util.HexFormat
        .of()
        .parseHex(text)

/**
 * SHA-256 and Ed25519 through the JCA, with the one key of the tests (RFC 8032 TEST 1, which the whole world knows).
 */
internal fun testCrypto(): JcaCrypto = JcaCrypto.create(mapOf(KEY_ID to unhex(TEST1_PUBLIC)))

/** [size] bytes that differ from byte to byte and from [salt] to [salt]. */
internal fun imageBytes(
    size: Int,
    salt: Int = 0,
): ByteArray = ByteArray(size) { ((it * 31 + salt * 7 + it / 251) and 0xFF).toByte() }

/**
 * A release of [bytes] as version [version], signed with the test key and named [keyId]; [flip] changes one bit of the
 * signature, [tweak] changes the manifest before it is signed.
 */
internal fun release(
    bytes: ByteArray,
    version: Version = V2,
    flip: Boolean = false,
    keyId: Long = KEY_ID,
    tweak: (Manifest) -> Manifest = { it },
): UpdateRelease {
    val manifest =
        tweak(
            Manifest(
                imageSize = bytes.size.toLong(),
                imageDigest = testCrypto().digest(bytes),
                version = version,
                securityVersion = 1,
                productId = PRODUCT,
            ),
        )
    val body = manifest.encode()
    val key = KeyFactory.getInstance("Ed25519").generatePrivate(PKCS8EncodedKeySpec(unhex(PKCS8_PREFIX + TEST1_SEED)))
    val signature = Signature.getInstance("Ed25519")
    signature.initSign(key)
    signature.update(body)
    val signed = signature.sign()
    if (flip) signed[0] = (signed[0].toInt() xor 1).toByte()
    return UpdateRelease(SignedManifest(body, keyId, signed), MemoryImage(bytes), "r-$version")
}

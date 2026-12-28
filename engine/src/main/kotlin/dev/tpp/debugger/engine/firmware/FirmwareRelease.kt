package dev.tpp.debugger.engine.firmware

import dev.tpp.updates.UpdateRelease
import dev.tpp.updates.core.Manifest
import dev.tpp.updates.core.MemoryImage
import dev.tpp.updates.core.SignedManifest
import dev.tpp.updates.core.Version
import java.security.MessageDigest

private const val KEY_BYTES = 4
private const val SIGNATURE_BYTES = 64
private const val BYTE = 0xFF
private const val MEGABYTE = 1024 * 1024

/** The two files are not a release that can be sent; [message] says why in one sentence. */
class BadRelease(
    message: String,
) : Exception(message)

/**
 * An image and the signed manifest that describes it. The two fit: the size and the SHA-256 were compared. Whether the
 * signature is good is not known here, because this app holds no key.
 */
class FirmwareRelease private constructor(
    internal val update: UpdateRelease,
    manifest: Manifest,
) {
    /** The version of the image. */
    val version: String = manifest.version.toString()

    /** The size of the image in bytes. */
    val size: Long = manifest.imageSize

    /** The lowest version that must run on the board now, or null when any will do. */
    val needs: String? = manifest.minCurrentVersion.takeIf { it > Version.ZERO }?.toString()

    /** The number of the key that signed the manifest. */
    val keyId: Long = update.manifest.keyId

    /** The first digits of the SHA-256 of the image. */
    val fingerprint: String = fingerprintOf(manifest.imageDigest)

    /** Reading a release from its files. */
    companion object {
        /** The largest image that is read, in bytes. */
        const val LARGEST_IMAGE: Int = 16 * MEGABYTE

        /** The size of a manifest file, in bytes: the number of the key, the body and the signature. */
        const val MANIFEST_BYTES: Int = KEY_BYTES + Manifest.BODY_SIZE + SIGNATURE_BYTES

        /** Reads [image] and the [manifest] file that updates_sign wrote for it; a [BadRelease] says what is wrong. */
        fun read(
            image: ByteArray,
            manifest: ByteArray,
        ): FirmwareRelease {
            if (manifest.size != MANIFEST_BYTES) throw BadRelease("This is no manifest: a manifest file has $MANIFEST_BYTES bytes.")
            if (image.size > LARGEST_IMAGE) throw BadRelease("The image is larger than ${LARGEST_IMAGE / MEGABYTE} MB, which is the limit of the app.")
            val key = (0 until KEY_BYTES).fold(0L) { sum, at -> sum or ((manifest[at].toLong() and BYTE.toLong()) shl (Byte.SIZE_BITS * at)) }
            val body = manifest.copyOfRange(KEY_BYTES, KEY_BYTES + Manifest.BODY_SIZE)
            val read = Manifest.decode(body)
            if (read.structure() != null) throw BadRelease("This is no manifest that the app knows. Make it with updates_sign.")
            if (read.imageSize != image.size.toLong()) throw BadRelease("The manifest is for an image of ${read.imageSize} bytes, and this one has ${image.size}.")
            if (!MessageDigest.getInstance("SHA-256").digest(image).contentEquals(read.imageDigest)) throw BadRelease("The manifest is for another image of the same size.")
            val signed = SignedManifest(body, key, manifest.copyOfRange(KEY_BYTES + Manifest.BODY_SIZE, manifest.size))
            return FirmwareRelease(UpdateRelease(signed, MemoryImage(image), read.version.toString()), read)
        }
    }
}

package dev.tpp.debugger.engine.firmware

import dev.tpp.updates.core.Sha256
import java.security.MessageDigest

/** SHA-256 of the platform. The app gives Link's updates nothing else: no key, and no check of signatures. */
internal object Sha256Jca : Sha256 {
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
}

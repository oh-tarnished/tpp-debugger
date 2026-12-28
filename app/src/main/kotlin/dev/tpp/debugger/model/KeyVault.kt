package dev.tpp.debugger.model

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts small secrets with a key that never leaves it. */
interface KeyVault {
    /** Encrypts [plain]; [bound] must be the same when it is opened. Throws [GeneralSecurityException] when it cannot. */
    fun seal(
        plain: ByteArray,
        bound: ByteArray,
    ): ByteArray

    /** What [seal] was given, or null when [sealed] or [bound] is something else, or the key of the vault is gone. */
    fun open(
        sealed: ByteArray,
        bound: ByteArray,
    ): ByteArray?
}

/** AES-256-GCM with a key that the Android Keystore makes and keeps: the app can use it, but cannot read it. */
class AndroidVault : KeyVault {
    override fun seal(
        plain: ByteArray,
        bound: ByteArray,
    ): ByteArray =
        guarded {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, key() ?: makeKey())
            cipher.updateAAD(bound)
            cipher.iv + cipher.doFinal(plain)
        }

    override fun open(
        sealed: ByteArray,
        bound: ByteArray,
    ): ByteArray? =
        try {
            guarded {
                val key = key()
                if (key == null || sealed.size <= NONCE_BYTES) return@guarded null
                val cipher = Cipher.getInstance(CIPHER)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES))
                cipher.updateAAD(bound)
                cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
            }
        } catch (_: GeneralSecurityException) {
            null
        }

    /** The Keystore reports some faults with an unchecked exception. */
    private fun <T> guarded(work: () -> T): T =
        try {
            work()
        } catch (fault: ProviderException) {
            throw GeneralSecurityException("the Android Keystore failed", fault)
        }

    private fun key(): SecretKey? = KeyStore.getInstance(STORE).apply { load(null) }.getKey(ALIAS, null) as? SecretKey

    private fun makeKey(): SecretKey {
        val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        val spec =
            KeyGenParameterSpec
                .Builder(ALIAS, purposes)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "link-keys"
        const val CIPHER = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val TAG_BITS = 128
        const val NONCE_BYTES = 12
    }
}

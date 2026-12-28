package dev.tpp.debugger.model

import android.content.Context
import android.util.AtomicFile
import dev.tpp.debugger.engine.session.LinkKey
import dev.tpp.debugger.engine.session.Target
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest

/** A key that is kept for a target: its number, and a mark that changes whenever the key is given again. */
data class KeptKey(
    /** The number of the key. */
    val id: Int,
    /** Another one for every time that a key is kept. It says nothing about the key. */
    val mark: String,
)

/**
 * The keys of the targets, in the private folder of the app, each one encrypted by [vault]. A file is bound to its target
 * and its number, so a copied file opens for no other target. Only the number can be read without the vault.
 */
class LinkKeys(
    context: Context,
    private val vault: KeyVault,
) {
    private val root = File(context.filesDir, "link-keys")
    private val now = MutableStateFlow(readAll())

    /** What is kept, by [nameOf] the target. It is there from the start, so that nobody connects without a key by accident. */
    val kept: StateFlow<Map<String, KeptKey>> = now

    /** What is kept for [target], or null. */
    fun of(target: Target): KeptKey? = kept.value[nameOf(target)]

    /** Keeps [secret] with the number [id] for [target], in place of an earlier one; false when the phone cannot. */
    @Synchronized
    fun keep(
        target: Target,
        id: Int,
        secret: ByteArray,
    ): Boolean {
        val name = nameOf(target)
        val file = AtomicFile(File(root, name))
        return try {
            val sealed = vault.seal(secret, boundTo(name, id))
            root.mkdirs()
            val out = file.startWrite()
            try {
                out.write(byteArrayOf(FORMAT, id.toByte()) + sealed)
                file.finishWrite(out)
            } catch (full: IOException) {
                file.failWrite(out)
                throw full
            }
            now.update { it + (name to KeptKey(id, digest(sealed))) }
            true
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IOException) {
            false
        }
    }

    /** The key for [target], or null when there is none that this phone can open. */
    fun open(target: Target): LinkKey? {
        val name = nameOf(target)
        val content = readOrNull(File(root, name)) ?: return null
        val id = content[1].toUByte().toInt()
        val secret = vault.open(content.copyOfRange(HEAD_BYTES, content.size), boundTo(name, id)) ?: return null
        return try {
            if (secret.size == LinkKey.BYTES) LinkKey(id, secret) else null
        } finally {
            secret.fill(0)
        }
    }

    /** Deletes the key for [target]. */
    @Synchronized
    fun delete(target: Target) {
        val name = nameOf(target)
        AtomicFile(File(root, name)).delete()
        now.update { it - name }
    }

    /** The name of the file for [target]; it does not show the address. */
    fun nameOf(target: Target): String = digest("${target.carrier.name} ${target.id}".encodeToByteArray())

    // A file that cannot be understood still counts, so that the app does not connect as if there had never been a key.
    private fun readAll(): Map<String, KeptKey> =
        root.listFiles().orEmpty().filter { it.name.length == NAME_LENGTH }.associate { file ->
            val content = readOrNull(file)
            file.name to KeptKey(content?.get(1)?.toUByte()?.toInt() ?: 0, content?.let { digest(it.copyOfRange(HEAD_BYTES, it.size)) }.orEmpty())
        }

    private fun readOrNull(file: File): ByteArray? =
        try {
            AtomicFile(file).readFully().takeIf { it.size > HEAD_BYTES && it[0] == FORMAT }
        } catch (_: IOException) {
            null
        }

    private fun boundTo(
        name: String,
        id: Int,
    ): ByteArray = "link key $id for $name".encodeToByteArray()

    private fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).copyOf(NAME_LENGTH / 2).toHexString()

    private companion object {
        const val FORMAT: Byte = 1
        const val HEAD_BYTES = 2
        const val NAME_LENGTH = 32
    }
}

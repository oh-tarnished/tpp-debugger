package dev.tpp.debugger

import android.app.Application
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.LinkKey
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.model.AndroidVault
import dev.tpp.debugger.model.LinkKeys
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.security.Security
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whether [folder] holds [secret] anywhere, as bytes or as digits. */
internal fun holds(
    folder: File,
    secret: ByteArray,
): Boolean =
    folder.walk().filter { it.isFile }.any { file ->
        val text = file.readBytes().toHexString()
        secret.toHexString() in text || secret.toHexString().encodeToByteArray().toHexString() in text
    }

/** How the keys of the links are kept, with a keystore in memory. The Android Keystore itself needs a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LinkKeysTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val board = Target("192.168.1.20:4000", "board", Carrier.UDP)
    private val other = Target("192.168.1.21:4000", "other", Carrier.UDP)
    private val secret = Random.nextBytes(LinkKey.BYTES)

    private fun keys() = LinkKeys(app, AndroidVault())

    private fun fileOf(target: Target) = File(app.filesDir, "link-keys/${keys().nameOf(target)}")

    /** Gives every test an empty keystore. */
    @Before
    fun start(): Unit = TestKeystore.install()

    @Test
    fun aKeyIsKeptEncryptedFoundAgainAndDeleted() {
        assertTrue(keys().keep(board, 200, secret))
        assertFalse(holds(app.dataDir, secret))
        val later = keys()
        assertEquals(200, later.of(board)?.id)
        assertNull(later.of(other))
        val key = assertNotNull(later.open(board))
        assertEquals(200, key.id)
        key.read { assertContentEquals(secret, it) }
        later.delete(board)
        assertNull(later.of(board))
        assertFalse(fileOf(board).exists())
    }

    @Test
    fun theSameKeyLooksDifferentEachTime() {
        val keys = keys()
        keys.keep(board, 1, secret)
        val first = fileOf(board).readBytes()
        val mark = keys.of(board)
        keys.keep(board, 1, secret)
        assertFalse(first.contentEquals(fileOf(board).readBytes()))
        assertNotEquals(mark, keys.of(board))
        assertEquals(keys.of(board), keys().of(board))
    }

    @Test
    fun aFileOpensOnlyForItsTargetAndItsNumber() {
        val keys = keys()
        keys.keep(board, 1, secret)
        fileOf(board).copyTo(fileOf(other))
        assertNotNull(keys().of(other))
        assertNull(keys().open(other))
        val content = fileOf(board).readBytes()
        fileOf(board).writeBytes(content.copyOf().also { it[1] = 2 })
        assertNull(keys().open(board))
        fileOf(board).writeBytes(content.copyOf(5))
        assertNull(keys().open(board))
        assertNotNull(keys().of(board), "a damaged key still counts, so that nobody connects without it by accident")
        fileOf(board).writeBytes(ByteArray(0))
        assertNotNull(keys().of(board))
    }

    @Test
    fun aLostKeystoreOpensNothing() {
        keys().keep(board, 1, secret)
        TestKeystore.keys.clear()
        assertNull(keys().open(board))
        assertNotNull(keys().of(board))
    }

    @Test
    fun aPhoneWithoutAKeystoreKeepsNothing() {
        Security.removeProvider("AndroidKeyStore")
        assertFalse(keys().keep(board, 1, secret))
        assertNull(keys().of(board))
        assertFalse(holds(app.dataDir, secret))
    }
}

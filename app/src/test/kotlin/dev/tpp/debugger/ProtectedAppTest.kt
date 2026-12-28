package dev.tpp.debugger

import android.content.ClipboardManager
import android.view.WindowManager
import androidx.activity.viewModels
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.session.LinkKey
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.model.Address
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.model.recording
import dev.tpp.link.adapters.jca.JcaLinkCrypto
import dev.tpp.link.core.KeyLookup
import dev.tpp.link.core.SecurityConfig
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The whole app with a device that wants a protected link. The key is made for each run. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h1800dp-xhdpi")
class ProtectedAppTest : AppHarness() {
    private val secret = Random.nextBytes(LinkKey.BYTES)
    private val digits = secret.toHexString()
    private val hidden get() = rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
    private val passwords = SemanticsMatcher("is a password") { it.config.getOrNull(SemanticsProperties.Password) != null }

    /** Gives the app a keystore. */
    @Before
    fun start(): Unit = TestKeystore.install()

    @Test
    fun aKeyIsGivenKeptAndUsedAndNeverSeenAgain() {
        val (phone, board) = freePorts()
        val security = SecurityConfig(JcaLinkCrypto.create(), 7, KeyLookup { if (it == 7) secret.copyOf() else null })
        serveThermometer(phone, board, RAW_THERMOMETER.config.copy(security = security))
        rule.mainClock.autoAdvance = false
        val model by rule.activity.viewModels<DebuggerModel>()
        val address = Address("127.0.0.1:$board", phone, RAW_THERMOMETER.id)
        rule.runOnUiThread { model.addresses.add(address) }
        tapWhenThere(address.address)
        tapWhenThere("Start debugging")
        waitFor("The link cannot be protected")
        assertFalse(hidden)
        tapWhenThere("Show me where")
        waitFor("No key")
        assertTrue(hidden)
        rule.onNodeWithText("Number of the key").performTextReplacement("7")
        rule.onNode(passwords).performTextInput(digits)
        settle()
        val field = rule.onNode(passwords).fetchSemanticsNode().config
        assertEquals(emptyList(), field.filter { (_, value) -> digits in value.toString() }.map { it.key.name }, "the field tells its digits")
        assertEquals("", field.getOrNull(SemanticsProperties.FillableData)?.textValue.toString())
        tapWhenThere("Keep key")
        waitFor("Key 7")
        waitFor("0 of 64 digits, 0 to 9 and a to f")
        tapWhenThere("Connect again")
        waitFor("No problems found")
        waitFor("Yes, with key 7")
        assertFalse(hidden)
        val holder = model.current.value!!
        assertIs<Status.Open>(holder.session.status.value)
        assertFalse(digits in holder.recording().lowercase())
        assertTrue("\"protected\":true" in holder.recording())
        assertFalse(holds(rule.activity.dataDir, secret))
        assertNull(rule.activity.getSystemService(ClipboardManager::class.java).primaryClip)
        assertTrue(ShadowLog.getLogs().none { digits in "${it.msg} ${it.throwable}".lowercase() })
        open("Tools")
        tapWhenThere("Encryption")
        rule.onNodeWithContentDescription("Delete this key").performClick()
        settle()
        assertEquals(7, model.keys.of(address.target())?.id)
        tapWhenThere("Delete")
        waitFor("No key")
        assertNull(model.keys.of(address.target()))
    }

    @Test
    fun aKeyThatCannotBeOpenedStopsTheConnection() {
        val (phone, board) = freePorts()
        serveThermometer(phone, board)
        rule.mainClock.autoAdvance = false
        val model by rule.activity.viewModels<DebuggerModel>()
        val target = Address("127.0.0.1:$board", phone, RAW_THERMOMETER.id).target()
        assertTrue(model.keys.keep(target, 1, secret))
        TestKeystore.keys.clear()
        rule.runOnUiThread {
            model.connect(target, RAW_THERMOMETER)
            model.navigator.open(Screen.Health)
        }
        waitFor("It did not connect")
        assertEquals(0, model.current.value!!.view.value.counts.sent)
        tapWhenThere("Show me where")
        waitFor("Key 1")
    }
}

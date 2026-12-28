package dev.tpp.debugger

import androidx.activity.viewModels
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.tests.TestState
import dev.tpp.debugger.model.Address
import dev.tpp.debugger.model.DebuggerModel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

/** The whole app as it starts on a phone, debugging a real Link peer over UDP on this computer. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h1800dp-xhdpi")
class AppTest : AppHarness() {
    @Test
    fun itStartsWithDiscoverAndAsksForBluetooth() {
        rule.onNodeWithText("Allow Bluetooth").assertExists()
        rule.onNodeWithContentDescription("Health").performClick()
        rule.onNodeWithText("Nothing to show yet").assertExists()
    }

    @Test
    fun itDebugsADeviceFromTheAddressToTheTests() {
        val (phone, board) = freePorts()
        serveThermometer(phone, board)
        rule.mainClock.autoAdvance = false
        val model by rule.activity.viewModels<DebuggerModel>()
        rule.runOnUiThread { model.addresses.add(Address("127.0.0.1:$board", phone, RAW_THERMOMETER.id)) }
        tapWhenThere("127.0.0.1:$board")
        tapWhenThere("Start debugging")
        waitFor("No problems found")
        open("Traffic")
        waitFor("Reading")
        open("Calls")
        tapWhenThere("Send")
        waitFor("OK")
        open("Tools")
        tapWhenThere("End-to-end tests")
        tapWhenThere("Run all tests")
        waitFor("6 of 6 passed")
        assertTrue(model.current.value!!.view.value.tests.all { it.state == TestState.PASSED })
    }
}

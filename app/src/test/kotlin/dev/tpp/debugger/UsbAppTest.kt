package dev.tpp.debugger

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.serial.SerialTransport
import dev.tpp.link.Ownership
import dev.tpp.link.startLink
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/** The whole app with a board on a USB cable. Android's side of the cable is [PretendUsb]; everything above it is real. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h1800dp-xhdpi")
class UsbAppTest : AppHarness() {
    private val board = PretendUsb.esp32()
    private val name = "USB JTAG/serial debug unit"

    @Test
    fun aBoardOnTheCableIsFoundAllowedAndDebugged() {
        rule.mainClock.autoAdvance = false
        PretendUsb.answer = true
        PretendUsb.plug(board, allowed = false)
        serve { scope -> startLink(scope, RAW_THERMOMETER.config, SerialTransport(PretendUsb.board, scope), Ownership.OWNED) }
        tapWhenThere(name)
        waitFor("USB cable")
        tapWhenThere("4-byte example")
        tapWhenThere("Start debugging")
        waitFor("No problems found")
        val settings = listOf(listOf(0x21, 0x20, 0, 0), listOf(0x21, 0x22, 3, 0))
        assertEquals(settings, PretendUsb.requests.toList())
        PretendUsb.pull(board)
        waitFor("The board is gone")
        rule.onNodeWithText("The cable was pulled, or the board restarted. Connect again.").assertExists()
    }

    @Test
    fun aBoardThatIsNotAllowedIsNotOpened() {
        rule.mainClock.autoAdvance = false
        PretendUsb.answer = false
        PretendUsb.plug(board, allowed = false)
        tapWhenThere(name)
        tapWhenThere("Start debugging")
        waitFor("Android does not let the app use the board until you allow it.")
        assertEquals(0, PretendUsb.requests.size)
    }

    @Test
    fun aCableWithoutADriverIsNamedAndCannotBeChosen() {
        rule.mainClock.autoAdvance = false
        val cable = PretendUsb.strange()
        PretendUsb.plug(cable, allowed = true)
        waitFor("On the cable, but the app has no driver for it: CP2102 USB to UART.")
        assertEquals(0, rule.onAllNodesWithText("Start debugging").fetchSemanticsNodes().size)
        PretendUsb.pull(cable)
        settle()
        rule.waitUntil(5_000) {
            settle()
            rule.onAllNodesWithText("On the cable, but the app has no driver for it: CP2102 USB to UART.").fetchSemanticsNodes().isEmpty()
        }
    }
}

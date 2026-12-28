package dev.tpp.debugger

import android.net.Uri
import androidx.activity.viewModels
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.model.Address
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.model.ReleasePart
import dev.tpp.debugger.model.Screen
import dev.tpp.updates.PretendBoard
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals

/** The whole app updates the firmware of a pretend board over UDP, with a power cut on the way. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h2400dp-xhdpi")
class FirmwareAppTest : AppHarness() {
    private val model by lazy { rule.activity.viewModels<DebuggerModel>().value }

    private fun choose(
        part: ReleasePart,
        bytes: ByteArray,
    ) {
        val file = File(rule.activity.cacheDir, "${part.name.lowercase()}.bin").apply { writeBytes(bytes) }
        rule.runOnUiThread { model.release.choose(part, Uri.fromFile(file)) }
    }

    private fun connect(
        port: Int,
        phone: Int,
        contract: String,
    ) {
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread {
            model.connect(Address("127.0.0.1:$port", phone, contract).target(), model.contracts.known.value.find(contract)!!)
            model.navigator.open(Screen.Tools)
        }
        tapWhenThere("Firmware update")
    }

    @Test
    fun aPersonIsAskedBeforeEachStep() {
        val (phone, port) = freePorts()
        val image = PretendBoard.image(60_000)
        PretendBoard(port, phone).use { board ->
            board.chunkMs = 5
            board.on()
            connect(port, phone, ProtoContract.updates().id)
            waitFor(PretendBoard.OLD)
            choose(ReleasePart.IMAGE, image)
            waitFor("The chosen file")
            choose(ReleasePart.MANIFEST, ByteArray(9))
            waitFor("This is no manifest: a manifest file has 176 bytes.")
            choose(ReleasePart.MANIFEST, PretendBoard.manifestFor(image))
            tapWhenThere("Send to the board")
            waitFor("Sending 1.1.0.2")
            while (board.offset < 15_000) Thread.sleep(20)
            board.cutPower()
            waitFor("The board is not connected now.")
            Thread.sleep(500)
            board.on()
            waitFor("1.1.0.2 is ready")
            assertEquals(1, board.attempts)
            tapWhenThere("Install")
            waitFor("Install 1.1.0.2?")
            tapWhenThere("Not now")
            Thread.sleep(500)
            assertEquals("READY", board.state)
            tapWhenThere("Install")
            tapWhenThere("Install")
            waitFor("1.1.0.2 runs on trial")
            assertEquals("1.1.0.2", board.running)
            tapWhenThere("Keep it")
            assertEquals("TRIAL", board.state)
            tapWhenThere("Keep it")
            waitFor("1.1.0.2 is there to stay")
            waitFor("1.0.0.1 to 1.1.0.2")
        }
    }

    @Test
    fun anotherContractSaysWhyItCannot() {
        val (phone, port) = freePorts()
        serveThermometer(phone, port)
        connect(port, phone, "raw-thermometer")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("so its firmware cannot be updated here", substring = true))
        assertEquals(0, rule.onAllNodesWithText("Image").fetchSemanticsNodes().size)
    }
}

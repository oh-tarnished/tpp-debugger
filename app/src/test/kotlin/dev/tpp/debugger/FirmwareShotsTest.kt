package dev.tpp.debugger

import dev.tpp.debugger.engine.firmware.Attempt
import dev.tpp.debugger.engine.firmware.Board
import dev.tpp.debugger.engine.firmware.Doing
import dev.tpp.debugger.engine.firmware.FirmwareRelease
import dev.tpp.debugger.engine.firmware.FirmwareView
import dev.tpp.debugger.engine.firmware.Stage
import dev.tpp.debugger.model.ReleasePart
import dev.tpp.debugger.model.ReleaseView
import dev.tpp.debugger.model.Tab
import dev.tpp.debugger.screens.FirmwareActions
import dev.tpp.debugger.screens.FirmwareScreen
import dev.tpp.debugger.screens.FirmwareScreenView
import dev.tpp.updates.PretendBoard
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the Firmware update screen at the moments that matter. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h1500dp-xhdpi")
class FirmwareShotsTest(
    look: Look,
) : Shots(look) {
    private val image = PretendBoard.image(498_000)
    private val release = FirmwareRelease.read(image, PretendBoard.manifestFor(image, "1.5.0.21"))
    private val files = ReleaseView(mapOf(ReleasePart.IMAGE to "light-1.5.0.bin", ReleasePart.MANIFEST to "light-1.5.0.manifest"), release = release)
    private val before = Attempt(1, Stage.KEPT, "1.3.0.12", "1.4.2.17", 480_000, 480_000, "0011223344556677")
    private val failed = Attempt(2, Stage.WENT_BACK, "1.4.2.17", "1.4.9.20", 490_000, 490_000, "8899aabbccddeeff", "The new version restarted before it was kept.")

    private fun attempt(
        stage: Stage,
        offset: Long = image.size.toLong(),
    ) = Attempt(3, stage, "1.4.2.17", "1.5.0.21", offset, image.size.toLong(), release.fingerprint)

    private fun draw(
        name: String,
        firmware: FirmwareView,
        files: ReleaseView = ReleaseView(),
    ) = shot(name, Tab.TOOLS) { FirmwareScreen(FirmwareScreenView("Build light", "Updates", fits = true, isOpen = true, firmware, files), FirmwareActions()) }

    @Test
    fun chosen() = draw("firmware", FirmwareView(Board("1.4.2.17", kept = true, room = 1_572_864, asksPhone = true), history = listOf(failed, before)), files)

    @Test
    fun sending() {
        val now = attempt(Stage.SENDING, 211_000)
        draw("firmware-sending", FirmwareView(Board("1.4.2.17", kept = true, room = 1_572_864, asksPhone = true), now, listOf(now, failed, before), Doing.SENDING, 11_200), files)
    }

    @Test
    fun trial() {
        val now = attempt(Stage.TRIAL)
        draw("firmware-trial", FirmwareView(Board("1.5.0.21", kept = false, room = 1_572_864, asksPhone = true), now, listOf(now, failed, before)))
    }

    /** Every look. */
    companion object {
        /** The looks. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun parameters(): List<Any> = Look.entries
    }
}

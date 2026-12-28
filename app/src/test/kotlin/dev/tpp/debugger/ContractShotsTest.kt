package dev.tpp.debugger

import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.model.ChosenFile
import dev.tpp.debugger.model.ContractPart
import dev.tpp.debugger.model.DraftView
import dev.tpp.debugger.model.Tab
import dev.tpp.debugger.screens.AddContractActions
import dev.tpp.debugger.screens.AddContractScreen
import dev.tpp.debugger.screens.ContractRow
import dev.tpp.debugger.screens.TargetRow
import dev.tpp.debugger.screens.TargetsActions
import dev.tpp.debugger.screens.TargetsScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws what a person sees while adding a contract. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xhdpi")
class ContractShotsTest(
    look: Look,
) : Shots(look) {
    private val files = mapOf(ContractPart.DESCRIPTORS to ChosenFile("two.binpb", ByteArray(0)), ContractPart.NUMBERS to ChosenFile("two.link.json", ByteArray(0)))

    @Test
    fun add() = shot("contract", Tab.TARGETS) { AddContractScreen(DraftView(files, contract = Fixtures.twoServices()), false, AddContractActions()) }

    @Test
    fun problem() =
        shot("contract-problem", Tab.TARGETS) {
            val words = "The descriptor set has no acme.thermo.v1.Device.ReportUptime. Give protoc every .proto of the link, or check that the two files belong together."
            AddContractScreen(DraftView(files, problem = words), false, AddContractActions())
        }

    @Test
    @Config(qualifiers = "w412dp-h1240dp-xhdpi")
    fun targets() =
        shot("targets", Tab.TARGETS) {
            val rows =
                listOf(
                    TargetRow("tpp-thermometer", "Bluetooth, 4-byte example", Carrier.BLUETOOTH, "Connected", true, true, {}),
                    TargetRow("192.168.1.20:4000", "UDP, thermo.proto", Carrier.UDP, "Saved", null, false, {}, {}),
                )
            TargetsScreen(rows, emptyList(), TargetsActions(), listOf(ContractRow(Fixtures.twoServices(), null) {}))
        }

    /** Every look. */
    companion object {
        /** The looks. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun parameters(): List<Any> = Look.entries
    }
}

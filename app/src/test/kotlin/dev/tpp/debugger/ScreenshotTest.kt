package dev.tpp.debugger

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.tpp.debugger.app.MainBar
import dev.tpp.debugger.app.NothingYet
import dev.tpp.debugger.bluetooth.Heard
import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.ConnectProblem
import dev.tpp.debugger.engine.session.ProblemKind
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.engine.tests.Trouble
import dev.tpp.debugger.engine.tests.TroubleResult
import dev.tpp.debugger.model.Address
import dev.tpp.debugger.model.FormState
import dev.tpp.debugger.model.Found
import dev.tpp.debugger.model.ScanStop
import dev.tpp.debugger.model.Tab
import dev.tpp.debugger.model.TrafficState
import dev.tpp.debugger.model.Work
import dev.tpp.debugger.screens.BreakActions
import dev.tpp.debugger.screens.BreakScreen
import dev.tpp.debugger.screens.CallActions
import dev.tpp.debugger.screens.CallsScreen
import dev.tpp.debugger.screens.DiagnoseScreen
import dev.tpp.debugger.screens.Diagnosis
import dev.tpp.debugger.screens.DiscoverActions
import dev.tpp.debugger.screens.DiscoverScreen
import dev.tpp.debugger.screens.ExamplesScreen
import dev.tpp.debugger.screens.HealthActions
import dev.tpp.debugger.screens.HealthScreen
import dev.tpp.debugger.screens.MessageScreen
import dev.tpp.debugger.screens.TargetRow
import dev.tpp.debugger.screens.TargetsActions
import dev.tpp.debugger.screens.TargetsScreen
import dev.tpp.debugger.screens.TestsScreen
import dev.tpp.debugger.screens.ToolsScreen
import dev.tpp.debugger.screens.TrafficActions
import dev.tpp.debugger.screens.TrafficScreen
import dev.tpp.debugger.theme.DebuggerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val SETTLE_MS = 700L

/** Draws every screen, light and dark, into the folder screenshots, to compare them with the design. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xhdpi")
class ScreenshotTest(
    private val dark: Boolean,
) {
    /** Holds the screen; its clock stands still, because the loading shapes never stop moving. */
    @get:Rule
    val rule = createComposeRule()

    private fun shot(
        name: String,
        tab: Tab,
        content: @Composable () -> Unit,
    ) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            DebuggerTheme(dark) {
                Scaffold(bottomBar = { MainBar(tab) {} }) { insets -> Box(Modifier.padding(insets)) { content() } }
            }
        }
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.onRoot().captureRoboImage("../screenshots/$name-${if (dark) "dark" else "light"}.png")
    }

    private val heard = Heard(Target("AA:BB:CC:DD:EE:FF", "tpp-thermometer", Carrier.BLUETOOTH), -58)
    private val address = Address("192.168.1.20:4000", 4001, ProtoContract.starter().id)

    @Test
    @Config(qualifiers = "w412dp-h1240dp-xhdpi")
    fun discover() =
        shot("discover", Tab.TARGETS) {
            DiscoverScreen(Found(null, listOf(heard)), listOf(address), DiscoverActions(), start = heard.target.id)
        }

    @Test
    fun discoverWithoutPermission() =
        shot("discover-permission", Tab.TARGETS) { DiscoverScreen(Found(ScanStop.PERMISSION), emptyList(), DiscoverActions()) }

    @Test
    fun nothing() = shot("nothing", Tab.HEALTH) { NothingYet {} }

    @Test
    @Config(qualifiers = "w412dp-h1240dp-xhdpi")
    fun healthGood() = shot("health", Tab.HEALTH) { HealthScreen(Fixtures.view(), HealthActions()) }

    @Test
    fun healthBad() = shot("health-problem", Tab.HEALTH) { HealthScreen(Fixtures.view(bad = true), HealthActions()) }

    @Test
    fun healthConnecting() =
        shot("health-connecting", Tab.HEALTH) {
            HealthScreen(Fixtures.view(status = Status.Connecting(750_000, false), events = emptyList()), HealthActions())
        }

    @Test
    fun healthOldPairing() =
        shot("health-old-pairing", Tab.HEALTH) {
            val problem = ConnectProblem("The phone still has an old key (status 133).", ProblemKind.OLD_PAIRING, 133)
            HealthScreen(Fixtures.view(status = Status.Failed(problem), events = emptyList()), HealthActions())
        }

    @Test
    fun traffic() = shot("traffic", Tab.TRAFFIC) { TrafficScreen(Fixtures.view(bad = true), TrafficState(), TrafficActions()) }

    @Test
    fun trafficEmptySearch() =
        shot("traffic-nothing", Tab.TRAFFIC) {
            TrafficScreen(Fixtures.view(), TrafficState().apply { query = "humidity" }, TrafficActions())
        }

    @Test
    @Config(qualifiers = "w412dp-h1100dp-xhdpi")
    fun message() =
        shot("message", Tab.TRAFFIC) { MessageScreen(Fixtures.events(false).first { it.id == 100L }, true, {}, {}, {}) }

    @Test
    fun calls() =
        shot("calls", Tab.CALLS) {
            val view = Fixtures.view(work = Work(results = Fixtures.results()))
            CallsScreen(view, FormState(view.contract), CallActions())
        }

    @Test
    fun callsOutsideTheRule() =
        shot("calls-outside", Tab.CALLS) {
            val view = Fixtures.view(contract = ProtoContract.starter())
            val form = FormState(view.contract)
            form.type(form.entry!!, form.entry!!.request.fields.first().path, "90")
            CallsScreen(view, form, CallActions())
        }

    @Test
    fun tools() = shot("tools", Tab.TOOLS) { ToolsScreen(Fixtures.view(), {}, {}) }

    @Test
    @Config(qualifiers = "w412dp-h1100dp-xhdpi")
    fun tests() =
        shot("tests", Tab.TOOLS) { TestsScreen(Fixtures.view(tests = Fixtures.running(), work = Work(testing = true)), {}, {}) }

    @Test
    @Config(qualifiers = "w412dp-h1100dp-xhdpi")
    fun breakIt() =
        shot("break", Tab.TOOLS) {
            val troubles =
                listOf(
                    TroubleResult(Trouble.CUT, true, "Connected again after 2.4 s"),
                    TroubleResult(Trouble.WRONG_VALUE, true, "SetInterval with 0 ms was refused"),
                )
            BreakScreen(Fixtures.view(work = Work(troubles = troubles, losePercent = 10)), BreakActions())
        }

    @Test
    @Config(qualifiers = "w412dp-h1240dp-xhdpi")
    fun targets() =
        shot("targets", Tab.TARGETS) {
            val rows =
                listOf(
                    TargetRow("tpp-thermometer", "Bluetooth, 4-byte example", false, "Connected", true, true, {}),
                    TargetRow("192.168.1.20:4000", "UDP, thermo.proto", true, "Saved", null, false, {}, {}),
                )
            TargetsScreen(rows, emptyList(), TargetsActions())
        }

    @Test
    fun diagnose() = shot("diagnose", Tab.TARGETS) { DiagnoseScreen(Diagnosis("tpp-thermometer", true, 133), {}, {}, {}) }

    @Test
    fun examples() = shot("examples", Tab.TARGETS) { ExamplesScreen({}, {}) }

    /** Light and dark. */
    companion object {
        /** The values of dark. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun parameters(): List<Any> = listOf(false, true)
    }
}

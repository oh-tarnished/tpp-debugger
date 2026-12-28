package dev.tpp.debugger

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.model.FormState
import dev.tpp.debugger.model.Navigator
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.model.TrafficState
import dev.tpp.debugger.model.addressProblem
import dev.tpp.debugger.model.contractFor
import dev.tpp.debugger.screens.CallActions
import dev.tpp.debugger.screens.CallsScreen
import dev.tpp.debugger.screens.MessageScreen
import dev.tpp.debugger.screens.ToolsScreen
import dev.tpp.debugger.screens.nameOfHue
import dev.tpp.debugger.screens.TrafficActions
import dev.tpp.debugger.screens.TrafficScreen
import dev.tpp.debugger.theme.DebuggerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the screens do when a person uses them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xhdpi")
class ScreensTest {
    /** Holds the screen. */
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun aValueOutsideTheRuleIsSentOnlyWithSendAnyway() {
        val form = FormState(RAW_THERMOMETER)
        var sent: Map<String, String>? = null
        rule.setContent { DebuggerTheme { CallsScreen(Fixtures.view(), form, CallActions(send = { sent = form.valuesOf(it) })) } }
        rule.onNodeWithText("Send").assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextReplacement("0")
        rule.onNodeWithText("Outside the rule: at least 1 ms").assertIsDisplayed()
        rule.onNodeWithText("Send anyway").performClick()
        assertEquals(mapOf("ms" to "0"), sent)
        rule.onNode(hasSetTextAction()).performTextReplacement("abc")
        rule.onNodeWithText("Send anyway").assertIsNotEnabled()
    }

    @Test
    fun aColorIsChosenByItsNameOrWithASliderAndFollowsTheFinger() {
        val light = ProtoContract.light()
        val form = FormState(light)
        form.chosen = light.calls.first { it.name == "ShowColor" }.id
        val followed = mutableListOf<Map<String, String>>()
        rule.setContent { DebuggerTheme { CallsScreen(Fixtures.view(light), form, CallActions(follow = { followed += form.valuesOf(it) })) } }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Blue"))
        rule.onNodeWithText("Blue").performClick()
        val blue = mapOf("name" to "light", "color.hue_degrees" to "240", "color.saturation_percent" to "100", "color.brightness_percent" to "50")
        assertEquals(blue, followed.single())
        rule.onNodeWithContentDescription("Hue").performSemanticsAction(SemanticsActions.SetProgress) { move -> check(move(120f)) }
        assertEquals(blue + ("color.hue_degrees" to "120"), followed.last())
        rule.onNodeWithText("White").performClick()
        assertEquals("0", followed.last()["color.saturation_percent"])
        rule.onNodeWithText("Numbers").performClick()
        rule.onNodeWithContentDescription("hue_degrees").assertExists()
    }

    @Test
    fun aColorIsNotSentWhileTheSessionIsClosed() {
        val light = ProtoContract.light()
        val form = FormState(light)
        form.chosen = light.calls.first { it.name == "ShowColor" }.id
        var followed = 0
        val view = Fixtures.view(light, Status.Connecting(0, true))
        rule.setContent { DebuggerTheme { CallsScreen(view, form, CallActions(follow = { followed++ })) } }
        rule.onNodeWithContentDescription("Hue").performSemanticsAction(SemanticsActions.SetProgress) { move -> check(move(120f)) }
        assertEquals(0, followed)
    }

    @Test
    fun theNameOfADeviceChoosesItsContract() {
        assertEquals("buildlight.v1.BuildLight", contractFor("Build light").id)
        assertEquals(RAW_THERMOMETER, contractFor("tpp-thermometer"))
        assertEquals("acme.thermo.v1.Thermometer", contractFor("something else").id)
        assertEquals(listOf("Red", "Green", "Blue", "Red"), listOf(0, 120, 240, 359).map(::nameOfHue))
    }

    @Test
    fun nothingCanBeSentWhileTheSessionIsClosed() {
        val view = Fixtures.view(status = Status.Connecting(0, true))
        rule.setContent { DebuggerTheme { CallsScreen(view, FormState(RAW_THERMOMETER), CallActions()) } }
        // A loading shape never rests, but this screen has none: the button is simply off.
        rule.onNodeWithText("Send").assertIsNotEnabled()
    }

    @Test
    fun theFilterAndTheSearchNarrowTheList() {
        val state = TrafficState()
        var opened: Long? = null
        rule.setContent { DebuggerTheme { TrafficScreen(Fixtures.view(bad = true), state, TrafficActions(open = { opened = it })) } }
        rule.onNodeWithText("Problems").performClick()
        rule.onNodeWithText("Refused: the value is not allowed").performClick()
        assertEquals(111L, opened)
        rule.onNode(hasSetTextAction()).performTextInput("humidity")
        rule.onNodeWithText("Nothing matches. Try another word or filter.").assertIsDisplayed()
    }

    @Test
    fun pauseKeepsTheListAsItIs() {
        val state = TrafficState()
        rule.setContent { DebuggerTheme { TrafficScreen(Fixtures.view(), state, TrafficActions()) } }
        rule.onNodeWithText("Pause").performClick()
        assertNotNull(state.frozen)
        assertEquals(Fixtures.events(false).size, state.shown(emptyList()).size)
        rule.onNodeWithText("Resume").performClick()
        assertNull(state.frozen)
        rule.onNodeWithContentDescription("Mark this moment").assertIsDisplayed()
    }

    @Test
    fun aFieldShowsItsBytes() {
        val topic = ProtoContract.starter().topics.single()
        val bytes = topic.request.encode(mapOf("reading.centi_celsius" to "21.5", "reading.uptime" to "1.5"))
        val event = Fixtures.events(false).first().let { dev.tpp.debugger.engine.log.LogEvent(1, 0, it.way, it.kind, topic.name, "21.50 °C", payload = bytes, decoded = topic.request.decode(bytes)) }
        rule.setContent { DebuggerTheme { MessageScreen(event, false, {}, {}, {}) } }
        rule.onNodeWithText("The dark bytes hold reading.centi_celsius. Tap a field to find its bytes.").assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("reading.uptime"))
        rule.onNodeWithText("reading.uptime").performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("The dark bytes hold reading.uptime", substring = true))
        rule.onAllNodesWithText("Send it again").fetchSemanticsNodes().let { assertEquals(0, it.size) }
    }

    @Test
    fun whatIsNotThereYetDoesNothing() {
        var opened: Screen? = null
        rule.setContent { DebuggerTheme { ToolsScreen(Fixtures.view(), {}, { opened = it }) } }
        assertEquals(1, rule.onAllNodesWithText("Not available yet").fetchSemanticsNodes().size)
        rule.onNodeWithText("Save from the board").performClick()
        assertNull(opened)
        rule.onNodeWithText("Break it").performClick()
        assertEquals(Screen.Break, opened)
    }

    @Test
    fun theWayBackFollowsTheScreens() {
        val navigator = Navigator()
        assertEquals(Screen.Discover, navigator.now)
        navigator.open(Screen.Health)
        navigator.open(Screen.Message(7))
        navigator.back()
        assertEquals(Screen.Health, navigator.now)
        assertEquals(false, navigator.canGoBack)
    }

    @Test
    fun anAddressIsCheckedBeforeItIsKept() {
        assertNull(addressProblem("192.168.1.20:4000", ""))
        assertNull(addressProblem("192.168.1.20:4000", "4001"))
        assertNotNull(addressProblem("192.168.1.20", ""))
        assertNotNull(addressProblem("192.168.1.20:4000", "70000"))
    }
}

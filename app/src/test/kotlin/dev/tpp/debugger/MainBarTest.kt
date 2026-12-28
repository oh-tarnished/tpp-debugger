package dev.tpp.debugger

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.app.MainFrame
import dev.tpp.debugger.model.Tab
import dev.tpp.debugger.model.TrafficState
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
import kotlin.test.assertTrue

/** What the floating navigation bar does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xhdpi")
class MainBarTest {
    /** Holds the screen. */
    @get:Rule
    val rule = createComposeRule()

    private var tab by mutableStateOf(Tab.TRAFFIC)

    private fun show(fontScale: Float = 1f) =
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                DebuggerTheme {
                    MainFrame(tab.root, tab, { tab = it }) { TrafficScreen(Fixtures.view(), TrafficState(), TrafficActions()) }
                }
            }
        }

    private fun list() = rule.onNode(hasScrollAction() and hasSetTextAction().not())

    private fun healthTop() = rule.onNodeWithContentDescription("Health").getUnclippedBoundsInRoot().top

    @Test
    fun aTapOpensThePlaceAndShowsItsName() {
        show()
        rule.onNodeWithContentDescription("Tools").performClick()
        assertEquals(Tab.TOOLS, tab)
        rule.onNodeWithText("Tools").assertExists()
        rule.onNodeWithContentDescription("Traffic").assertExists()
    }

    @Test
    fun holdingAPlaceShowsItsName() {
        show()
        rule.onNodeWithContentDescription("Tools").performTouchInput { longClick() }
        rule.onNodeWithText("Tools").assertExists()
        assertEquals(Tab.TRAFFIC, tab)
    }

    @Test
    fun theBarLeavesOnTheWayDownAndReturnsOnTheWayUp() {
        show()
        val there = healthTop()
        list().performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertTrue(healthTop() > there + 60.dp, "the bar is still at ${healthTop()}")
        list().performTouchInput { swipeDown() }
        rule.waitForIdle()
        assertEquals(there, healthTop())
    }

    @Test
    fun theLastRowScrollsClearOfTheBar() {
        show()
        val bar = healthTop()
        val events = Fixtures.events(false)
        list().performScrollToIndex(events.size + 3)
        val row = rule.onNodeWithText(events.first().says).getUnclippedBoundsInRoot()
        assertTrue(row.bottom < bar, "the row ends at ${row.bottom}, the bar begins at $bar")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun allFivePlacesFitASmallPhoneWithBigText() {
        tab = Tab.TARGETS
        show(fontScale = 2f)
        for (one in Tab.entries.filter { it != tab }) {
            val at = rule.onNodeWithContentDescription(one.label).getUnclippedBoundsInRoot()
            assertTrue(at.left >= 0.dp && at.right <= 320.dp, "${one.label} is at ${at.left} to ${at.right}")
        }
        rule.onNodeWithText("Targets").assertIsSelected()
        rule.onNodeWithText("Targets").getUnclippedBoundsInRoot().let { assertTrue(it.right <= 320.dp, "Targets ends at ${it.right}") }
    }
}

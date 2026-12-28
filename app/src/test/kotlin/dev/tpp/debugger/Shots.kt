package dev.tpp.debugger

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.tpp.debugger.app.MainFrame
import dev.tpp.debugger.model.Tab
import dev.tpp.debugger.theme.DebuggerTheme
import org.junit.Rule

private const val SETTLE_MS = 700L
private const val SCREEN = "screen"

/** What a run of a screenshot test draws. */
enum class Look(
    /** Whether it uses the dark theme. */
    val dark: Boolean,
    /** Where the picture of a screen goes. */
    val file: (String) -> String,
) {
    /** The whole screen in light, however long it is, to compare with the design. */
    LIGHT(false, { "../screenshots/$it-light.png" }),

    /** The same in dark. */
    DARK(true, { "../screenshots/$it-dark.png" }),

    /** What a phone shows, in dark and always in the same size, for the documentation. */
    PHONE(true, { "../docs/assets/screens/$it.png" }),
}

/** Draws a screen in one [Look]. */
abstract class Shots(
    private val look: Look,
) {
    /** Holds the screen; its clock stands still, because the loading shapes never stop moving. */
    @get:Rule
    val rule = createComposeRule()

    /** Draws [content] in the place [tab] of the app, as the picture [name]. */
    protected fun shot(
        name: String,
        tab: Tab,
        content: @Composable () -> Unit,
    ) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            DebuggerTheme(look.dark) {
                Box((if (look == Look.PHONE) Modifier.size(412.dp, 892.dp) else Modifier.fillMaxSize()).testTag(SCREEN)) {
                    MainFrame(tab.root, tab, {}) { content() }
                }
            }
        }
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.onNodeWithTag(SCREEN).captureRoboImage(look.file(name))
    }
}

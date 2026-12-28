package dev.tpp.debugger.screens

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.firmware.speaksUpdates
import dev.tpp.debugger.engine.tests.TestState
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.model.SessionView
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.IconTile
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.TargetChip
import dev.tpp.debugger.ui.Title
import dev.tpp.debugger.ui.block

/** The tools. What has no engine yet says so and does nothing. */
@Composable
fun ToolsScreen(
    view: SessionView,
    onTargets: () -> Unit,
    onOpen: (Screen) -> Unit,
) {
    val done = view.tests.count { it.state == TestState.PASSED || it.state == TestState.FAILED }
    val passed = view.tests.count { it.state == TestState.PASSED }
    val tests = if (done == 0) "${view.tests.size} tests from the contract" else "$passed of ${view.tests.size} passed"
    Page {
        block { TargetChip(view.name, view.carrier, onTargets) }
        block { Title("Tools") }
        item { Tool(0, "End-to-end tests", tests, AppIcons.Tests) { onOpen(Screen.Tests) } }
        item { Tool(1, "Break it", "Cut, lose, slow down, send wrong values", AppIcons.Break) { onOpen(Screen.Break) } }
        val firmware = if (speaksUpdates(view.contract)) "Send a signed image, install it, go back" else "Only for a target that speaks Updates"
        item { Tool(2, "Firmware update", firmware, AppIcons.Firmware) { onOpen(Screen.Firmware) } }
        item { Tool(3, "Save from the board", NOT_YET, AppIcons.Save) }
        val key = view.keyId?.let { "This target has key $it" } ?: "This link is not protected"
        item { Tool(4, "Encryption", key, AppIcons.Lock) { onOpen(Screen.Encryption) } }
    }
}

/** The words for everything that the app cannot do yet. */
const val NOT_YET: String = "Not available yet"

private const val TOOLS = 5

@Composable
private fun Tool(
    at: Int,
    title: String,
    info: String,
    icon: ImageVector,
    onClick: (() -> Unit)? = null,
) {
    GroupRow(
        index = at,
        count = TOOLS,
        title = title,
        info = info,
        least = 88.dp,
        onClick = onClick,
        leading = { IconTile(icon) },
        trailing = if (onClick == null) null else ({ Icon(AppIcons.Next, null) }),
    )
}

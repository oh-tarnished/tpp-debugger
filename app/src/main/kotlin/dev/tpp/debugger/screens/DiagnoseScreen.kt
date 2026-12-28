package dev.tpp.debugger.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.BackRow
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.Heading
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.block
import dev.tpp.debugger.ui.monoTitle

/** What the app checked before it says that the device has forgotten this phone. */
class Diagnosis(
    /** The name of the target. */
    val name: String,
    /** Whether Bluetooth is on now. */
    val bluetoothOn: Boolean,
    /** The number that the phone gave, or null. */
    val status: Int?,
)

/** Explains an old pairing, and how a person ends it. The app cannot do it: only the settings of the phone can. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DiagnoseScreen(
    diagnosis: Diagnosis,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onAgain: () -> Unit,
) {
    val status = diagnosis.status?.let { " (status $it)" }.orEmpty()
    val on = if (diagnosis.bluetoothOn) "Yes" else "No, turn it on first"
    Page {
        block { BackRow(onBack) { Text(diagnosis.name, style = monoTitle()) } }
        block {
            Text("The device has forgotten this phone", Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmallEmphasized)
        }
        item { CheckRow(0, "Bluetooth is on", on, diagnosis.bluetoothOn) }
        item { CheckRow(1, "Device found", "It answered the phone", true) }
        item { CheckRow(2, "Pairing refused", "The phone still has an old key$status", false) }
        block { Heading("How to fix it") }
        STEPS.forEachIndexed { at, step ->
            item { GroupRow(at, STEPS.size, step, least = 64.dp, leading = { Text("${at + 1}", style = MaterialTheme.typography.headlineSmall) }) }
        }
        block {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Open Bluetooth settings", onSettings, Modifier.weight(1f))
                BigButton("Try again", onAgain, Modifier.weight(1f), quiet = true)
            }
        }
    }
}

private val STEPS = listOf("Open Bluetooth settings", "Forget this device", "Come back and connect again")

private const val CHECKS = 3

@Composable
private fun CheckRow(
    at: Int,
    title: String,
    info: String,
    good: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    GroupRow(
        index = at,
        count = CHECKS,
        title = title,
        info = info,
        least = 64.dp,
        leading = {
            val icon = if (good) AppIcons.Check else AppIcons.Cross
            Icon(icon, if (good) "Good" else "Not good", tint = if (good) colors.primary else colors.error)
        },
    )
}

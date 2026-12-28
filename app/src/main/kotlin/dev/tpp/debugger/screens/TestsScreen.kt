package dev.tpp.debugger.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.tests.TestState
import dev.tpp.debugger.model.SessionView
import dev.tpp.debugger.ui.BackRow
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Pill
import dev.tpp.debugger.ui.block
import dev.tpp.debugger.ui.monoTitle

/** The tests that the app makes from the contract, and how they stand. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TestsScreen(
    view: SessionView,
    onBack: () -> Unit,
    onRun: () -> Unit,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Page {
        block { BackRow(onBack, "End-to-end tests") }
        block { Score(view) { if (view.contract.own && !view.work.testing) asking = true else onRun() } }
        itemsIndexed(view.tests) { at, test ->
            GroupRow(
                index = at,
                count = view.tests.size,
                title = test.title,
                info = test.note,
                least = 64.dp,
                trailing = { TestPill(test.state) },
            )
        }
        block { Note("The tests come from the contract, so any .proto gets its own. What a test changes, it sets back at once.") }
    }
    if (asking) {
        AskToRun(view.contract, { asking = false }) {
            asking = false
            onRun()
        }
    }
}

/** The app cannot know what the calls of an added contract do, so a person says yes first. */
@Composable
private fun AskToRun(
    contract: Contract,
    onClose: () -> Unit,
    onRun: () -> Unit,
) {
    val names = contract.calls.joinToString(", ") { it.name }.ifEmpty { "No call" }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onRun) { Text("Run them") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
        title = { Text("Really call the device?") },
        text = { Text("The tests make these calls, also with values at and outside the limits: $names. Run them only when nothing can break.") },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Score(
    view: SessionView,
    onRun: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tests = view.tests
    val passed = tests.count { it.state == TestState.PASSED }
    val done = tests.count { it.state != TestState.WAITING && it.state != TestState.RUNNING }
    val running = view.work.testing
    Surface(shape = RoundedCornerShape(36.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(14.dp)) {
            Text(view.contract.source, style = monoTitle().copy(color = colors.onPrimaryContainer))
            Text(
                "$passed of ${tests.size} passed" + if (running) " so far" else "",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLargeEmphasized,
            )
            LinearWavyProgressIndicator(
                progress = { if (tests.isEmpty()) 0f else done / tests.size.toFloat() },
                modifier = Modifier.fillMaxWidth(),
                color = colors.onPrimaryContainer,
                trackColor = colors.onPrimaryContainer.copy(alpha = 0.2f),
            )
            Button(
                onClick = onRun,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                enabled = running || (view.isOpen && !view.work.busy),
                colors = ButtonDefaults.buttonColors(colors.onPrimaryContainer, colors.primaryContainer),
            ) {
                Text(if (running) "Stop" else "Run all tests", style = MaterialTheme.typography.labelLarge)
            }
            if (!running && !view.isOpen) Text("The session is not open, so the tests cannot run now.")
        }
    }
}

@Composable
private fun TestPill(state: TestState) {
    when (state) {
        TestState.WAITING -> Pill("Waiting")
        TestState.RUNNING -> Pill("Running")
        TestState.PASSED -> Pill("Passed", true)
        TestState.FAILED -> Pill("Failed", false)
        TestState.SKIPPED -> Pill("Skipped")
    }
}

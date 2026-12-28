package dev.tpp.debugger.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.contract.BadValue
import dev.tpp.debugger.engine.contract.Entry
import dev.tpp.debugger.engine.contract.check
import dev.tpp.debugger.engine.contract.colorFields
import dev.tpp.debugger.engine.session.CallResult
import dev.tpp.debugger.engine.session.Outcome
import dev.tpp.debugger.model.FormState
import dev.tpp.debugger.model.SessionView
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.Heading
import dev.tpp.debugger.ui.Choices
import dev.tpp.debugger.ui.NameChoices
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Pill
import dev.tpp.debugger.ui.TargetChip
import dev.tpp.debugger.ui.block
import dev.tpp.debugger.ui.monoTitle

/** What a person can do on the Calls screen. */
class CallActions(
    /** Opens the targets. */
    val targets: () -> Unit = {},
    /** Sends what the form holds. */
    val send: (Entry) -> Unit = {},
    /** Sends what the form holds while a finger moves a slider. */
    val follow: (Entry) -> Unit = {},
)

/** Asks the device to do something, with a form that is made from the contract. */
@Composable
fun CallsScreen(
    view: SessionView,
    form: FormState,
    actions: CallActions,
) {
    val calls = view.contract.calls
    Page {
        block { TargetChip(view.name, view.carrier, actions.targets) }
        val entry = form.entry
        if (entry == null) {
            block { Note("This contract has no calls.") }
        } else {
            if (calls.size > 1) {
                block { NameChoices(calls.map(Entry::name), calls.indexOf(entry), { form.chosen = calls[it].id }) }
            }
            block { CallCard(entry, form, view, actions) }
            if (view.contract.byTool.isNotEmpty()) block { Note("What changes the board is not a call here. Tools, Firmware update does it, and asks you first.") }
        }
        if (view.work.results.isNotEmpty()) {
            block { Heading("Answers") }
            view.work.results.forEachIndexed { at, result ->
                item { ResultRow(at, view.work.results.size, result) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CallCard(
    entry: Entry,
    form: FormState,
    view: SessionView,
    actions: CallActions,
) {
    val values = form.valuesOf(entry)
    val broken = entry.request.fields.any { it.check(values[it.path].orEmpty()) != null }
    val impossible = problemOf(entry, values)
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(36.dp)).padding(24.dp),
        Arrangement.spacedBy(16.dp),
    ) {
        if (view.contract.calls.size == 1) Text(entry.name, style = monoTitle())
        Text(entry.doc, style = MaterialTheme.typography.bodyLarge)
        val color = remember(entry) { entry.request.colorFields() }
        var numbers by rememberSaveable(entry.id) { mutableStateOf(false) }
        for (field in entry.request.fields) {
            if (color != null && !numbers && field.path in color.paths) continue
            FieldInput(field, values[field.path].orEmpty()) { form.type(entry, field.path, it) }
        }
        if (color != null) {
            if (!numbers) ColorInput(color, values, { path, text -> form.type(entry, path, text) }) { if (view.isOpen) actions.follow(entry) }
            Choices(listOf("Sliders", "Numbers"), if (numbers) 1 else 0, { numbers = it == 1 })
        }
        if (impossible != null) Text(impossible, color = MaterialTheme.colorScheme.error)
        BigButton(
            text = if (broken) "Send anyway" else "Send",
            onClick = { actions.send(entry) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
            enabled = impossible == null && view.isOpen,
        )
        if (!view.isOpen) Note("The session is not open, so nothing can be sent now.")
        if (view.work.calling) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                LoadingIndicator(Modifier.size(32.dp))
                Note("Waiting for the answer")
            }
        }
    }
}

/** Why these values cannot become a message at all, or null when they can. */
private fun problemOf(
    entry: Entry,
    values: Map<String, String>,
): String? =
    try {
        entry.request.encode(values)
        null
    } catch (bad: BadValue) {
        bad.message
    }

@Composable
private fun ResultRow(
    at: Int,
    count: Int,
    result: CallResult,
) {
    val word =
        when (result.outcome) {
            Outcome.ANSWERED -> "OK"
            Outcome.REFUSED -> "Refused"
            Outcome.FAILED -> "Failed"
        }
    GroupRow(
        index = at,
        count = count,
        title = result.words.replaceFirstChar(Char::uppercase),
        info = "${result.entry.name}, ${result.tookMs} ms",
        least = 64.dp,
        trailing = { Pill(word, result.outcome == Outcome.ANSWERED) },
    )
}

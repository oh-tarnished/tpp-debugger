package dev.tpp.debugger.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.EntryKind
import dev.tpp.debugger.model.ContractPart
import dev.tpp.debugger.model.DraftView
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.BackRow
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.IconTile
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Title
import dev.tpp.debugger.ui.block

/** What a person can do while adding a contract. */
class AddContractActions(
    /** Goes back without keeping anything. */
    val back: () -> Unit = {},
    /** Opens Android's file picker. */
    val choose: (ContractPart) -> Unit = {},
    /** Keeps the contract. */
    val keep: () -> Unit = {},
)

/** Adds a contract from two files. Nothing is kept before both are checked in full. */
@Composable
fun AddContractScreen(
    view: DraftView,
    replaces: Boolean,
    actions: AddContractActions,
) {
    Page {
        block { BackRow(actions.back) }
        block { Title("Add contract") }
        block { Note("Two files tell the app what your messages mean. It checks them before it keeps them, and they stay on this phone.") }
        ContractPart.entries.forEachIndexed { at, part ->
            val file = view.files[part]
            item(part.name) {
                GroupRow(
                    index = at,
                    count = ContractPart.entries.size,
                    title = part.title,
                    info = file?.name ?: part.hint,
                    selected = file != null,
                    least = 88.dp,
                    onClick = { actions.choose(part) },
                    leading = { IconTile(AppIcons.File, file != null) },
                    trailing = { if (file == null) Icon(AppIcons.Next, null) else Icon(AppIcons.Check, "Chosen") },
                )
            }
        }
        if (view.busy) block { Note("Checking the files", Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        view.problem?.let { problem -> block("problem") { ProblemCard(problem) } }
        view.contract?.let { contract -> block("contract") { Summary(contract, replaces) } }
        block { BigButton("Keep this contract", actions.keep, Modifier.fillMaxWidth(), enabled = view.contract != null && !view.busy) }
    }
}

@Composable
private fun ProblemCard(problem: String) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.errorContainer, RoundedCornerShape(28.dp))
            .padding(20.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(6.dp),
    ) {
        Text("This cannot be used", color = colors.onErrorContainer, style = MaterialTheme.typography.titleMedium)
        Text(problem, color = colors.onErrorContainer, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Summary(
    contract: Contract,
    replaces: Boolean,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(28.dp))
            .padding(20.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(6.dp),
    ) {
        Text(contract.title, style = MaterialTheme.typography.titleLarge)
        if (contract.about.isNotEmpty()) Text(contract.about, style = MaterialTheme.typography.bodyLarge)
        Note(contentsOf(contract))
        if (replaces) Note("It takes the place of the contract with the same name that you added before.")
    }
}

/** What [contract] has, in numbers. */
internal fun contentsOf(contract: Contract): String {
    fun count(
        number: Int,
        word: String,
    ) = if (number == 0) null else "$number $word" + if (number == 1) "" else "s"
    val other = contract.entries.count { it.kind == EntryKind.OTHER_STREAM }
    val streams = count(other, "stream")?.let { "$it that the app cannot send yet" }
    return listOfNotNull(count(contract.topics.size, "topic"), count(contract.calls.size, "call"), streams).joinToString(", ").ifEmpty { "Nothing that the app can use" }
}

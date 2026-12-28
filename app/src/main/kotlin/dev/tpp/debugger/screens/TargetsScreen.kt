package dev.tpp.debugger.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.model.BUILT_IN
import dev.tpp.debugger.model.Recording
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.Heading
import dev.tpp.debugger.ui.IconTile
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Pill
import dev.tpp.debugger.ui.Title
import dev.tpp.debugger.ui.block

/** One row of the targets: a session or an address. */
class TargetRow(
    /** The name of the target. */
    val name: String,
    /** What carries it, and what it speaks. */
    val info: String,
    /** Whether it is a network address. */
    val network: Boolean,
    /** Its state in one word. */
    val state: String,
    /** Whether that state is good, bad, or neither. */
    val good: Boolean?,
    /** Whether the other screens show it. */
    val current: Boolean,
    /** Opens it, or connects to it. */
    val open: () -> Unit,
    /** Forgets the address, or null when there is none to forget. */
    val forget: (() -> Unit)? = null,
)

/** One contract that a person added. */
class ContractRow(
    /** The contract, or null when its files are damaged. */
    val contract: Contract?,
    /** Why it cannot be read. */
    val problem: String?,
    /** Asks whether to delete it. */
    val delete: () -> Unit,
)

/** What a person can do on the Targets screen. */
class TargetsActions(
    /** Opens Discover. */
    val discover: () -> Unit = {},
    /** Opens the form for an address. */
    val add: () -> Unit = {},
    /** Opens the form for a contract. */
    val addContract: () -> Unit = {},
    /** Opens the examples. */
    val examples: () -> Unit = {},
    /** Shares a recording. */
    val share: (Recording) -> Unit = {},
    /** Asks whether to delete a recording. */
    val delete: (Recording) -> Unit = {},
)

/** What can be debugged, what the app can speak, and what was recorded. */
@Composable
fun TargetsScreen(
    rows: List<TargetRow>,
    recordings: List<Recording>,
    actions: TargetsActions,
    contracts: List<ContractRow> = emptyList(),
) {
    Page {
        block { Title("Targets") }
        if (rows.isEmpty()) block { Note("Nothing yet. Find a device, or add an address.") }
        rows.forEachIndexed { at, row -> item { OneTarget(at, rows.size, row) } }
        block {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Discover", actions.discover, Modifier.weight(1f))
                BigButton("Add address", actions.add, Modifier.weight(1f), quiet = true)
            }
        }
        contracts(contracts, actions.addContract)
        block { Heading("Recordings") }
        if (recordings.isEmpty()) block { Note("Save one from Traffic. It stays on this phone until you share it.") }
        recordings.forEachIndexed { at, recording ->
            item(recording.file.name) {
                GroupRow(
                    index = at,
                    count = recordings.size,
                    title = recording.name,
                    info = "${recording.size}. Tap to share",
                    least = 64.dp,
                    onClick = { actions.share(recording) },
                    trailing = { IconButton({ actions.delete(recording) }) { Icon(AppIcons.Cross, "Delete this recording") } },
                )
            }
        }
        block { BigButton("Open a built-in example", actions.examples, Modifier.fillMaxWidth(), quiet = true) }
        block { Heading("Other kinds of targets") }
        item { GroupRow(0, 3, "Boards on USB", NOT_YET, leading = { IconTile(AppIcons.Usb) }) }
        item { GroupRow(1, 3, "Services over gRPC", NOT_YET, leading = { IconTile(AppIcons.Address) }) }
        item { GroupRow(2, 3, "Tools of an agent, MCP", NOT_YET, leading = { IconTile(AppIcons.Agent) }) }
    }
}

private fun LazyListScope.contracts(
    own: List<ContractRow>,
    onAdd: () -> Unit,
) {
    val count = BUILT_IN.size + own.size
    block { Heading("Contracts") }
    BUILT_IN.forEachIndexed { at, contract ->
        item { GroupRow(at, count, contract.title, "${shortName(contract)}, built in", least = 64.dp) }
    }
    own.forEachIndexed { at, row ->
        item {
            GroupRow(
                index = BUILT_IN.size + at,
                count = count,
                title = row.contract?.title ?: "A contract that cannot be read",
                info = row.contract?.let { "${it.source}, ${contentsOf(it)}" } ?: row.problem.orEmpty(),
                least = 64.dp,
                trailing = { IconButton(row.delete) { Icon(AppIcons.Cross, "Delete this contract") } },
            )
        }
    }
    block { BigButton("Add contract", onAdd, Modifier.fillMaxWidth(), quiet = true) }
}

@Composable
private fun OneTarget(
    at: Int,
    count: Int,
    row: TargetRow,
) {
    GroupRow(
        index = at,
        count = count,
        title = row.name,
        info = row.info,
        mono = true,
        selected = row.current,
        least = 84.dp,
        onClick = row.open,
        leading = { IconTile(if (row.network) AppIcons.Network else AppIcons.Bluetooth, row.current) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(row.state, row.good)
                row.forget?.let { forget -> IconButton(forget) { Icon(AppIcons.Cross, "Forget this address") } }
            }
        },
    )
}

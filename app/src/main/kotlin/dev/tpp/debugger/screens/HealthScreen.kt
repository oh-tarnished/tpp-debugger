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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.log.Counts
import dev.tpp.debugger.engine.session.ProblemKind
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.model.SessionView
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Pairs
import dev.tpp.debugger.ui.TargetChip
import dev.tpp.debugger.ui.block
import dev.tpp.debugger.ui.spanOf

/** What a person can do on the Health screen. */
class HealthActions(
    /** Opens the targets. */
    val targets: () -> Unit = {},
    /** Opens the event that the verdict is about. */
    val problem: (Long) -> Unit = {},
    /** Opens the way out of an old pairing. */
    val diagnose: () -> Unit = {},
    /** Opens the key of the target. */
    val key: () -> Unit = {},
    /** Ends the session. */
    val disconnect: () -> Unit = {},
    /** Connects to the same target again. */
    val again: () -> Unit = {},
)

/** The connection in one look. */
@Composable
fun HealthScreen(
    view: SessionView,
    actions: HealthActions,
) {
    val failed = (view.status as? Status.Failed)?.problem?.kind
    val show =
        when {
            failed == ProblemKind.OLD_PAIRING -> actions.diagnose
            failed == ProblemKind.KEY || (view.status as? Status.Refused)?.aboutKey == true -> actions.key
            else -> view.health.problem?.let { id -> { actions.problem(id) } }
        }
    Page {
        block { TargetChip(view.name, view.carrier, actions.targets) }
        block { Verdict(view, show) }
        block { Arrivals(view.health.bars) }
        block { CountGrid(view.counts) }
        block { Pairs(factsOf(view)) }
        block {
            if (view.isOver) {
                BigButton("Connect again", actions.again, Modifier.fillMaxWidth())
            } else {
                BigButton("Disconnect", actions.disconnect, Modifier.fillMaxWidth(), quiet = true)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Verdict(
    view: SessionView,
    show: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(36.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(10.dp)) {
            if (view.status is Status.Connecting) LoadingIndicator(color = colors.onPrimaryContainer)
            Text(
                view.health.title,
                Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
                style = MaterialTheme.typography.displaySmallEmphasized,
            )
            Text(view.health.why, style = MaterialTheme.typography.bodyLarge)
            if (show != null) {
                Button(show, Modifier.heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(colors.onPrimaryContainer, colors.primaryContainer)) {
                    Text("Show me where")
                    Icon(AppIcons.Forward, null, Modifier.padding(start = 8.dp).size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun CountGrid(counts: Counts) {
    val rows =
        listOf(
            listOf("Received" to counts.received, "Sent" to counts.sent, "Sent again" to counts.again),
            listOf("Dropped" to counts.dropped, "Refused" to counts.refused, "Reconnects" to counts.reconnects),
        )
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        rows.forEachIndexed { row, cells ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                cells.forEachIndexed { column, (name, value) ->
                    val shape =
                        RoundedCornerShape(
                            topStart = corner(row == 0 && column == 0),
                            topEnd = corner(row == 0 && column == 2),
                            bottomEnd = corner(row == 1 && column == 2),
                            bottomStart = corner(row == 1 && column == 0),
                        )
                    Column(
                        Modifier
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.surfaceContainer, shape)
                            .heightIn(min = 82.dp)
                            .padding(14.dp, 12.dp)
                            .semantics(mergeDescendants = true) {},
                    ) {
                        Text(value.toString(), maxLines = 1, style = MaterialTheme.typography.headlineMedium)
                        Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

private fun corner(outer: Boolean) = if (outer) 28.dp else 8.dp

private fun factsOf(view: SessionView): List<Pair<String, String>> {
    val open = (view.status as? Status.Open)?.let { spanOf(view.elapsedMs - it.sinceMs) } ?: "Not open"
    val trouble =
        listOfNotNull(
            "loses ${view.work.losePercent}%".takeIf { view.work.losePercent > 0 },
            "waits ${view.work.delayMs} ms".takeIf { view.work.delayMs > 0 },
        ).joinToString(", ")
    return listOfNotNull(
        "Open for" to open,
        "Contract" to view.contract.title,
        "Largest packet" to if (view.unitSize == 0) "Not known" else "${view.unitSize} bytes",
        "Calls answered" to view.health.calls.toString(),
        "Protected" to view.protection,
        if (trouble.isEmpty()) null else "On purpose" to "Break it $trouble",
    )
}

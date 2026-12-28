package dev.tpp.debugger.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.tests.Trouble
import dev.tpp.debugger.model.SessionView
import dev.tpp.debugger.ui.BackRow
import dev.tpp.debugger.ui.Choices
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.Heading
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Pill
import dev.tpp.debugger.ui.Title
import dev.tpp.debugger.ui.block

private val LOSSES = listOf(0, 10, 30, 50)
private val DELAYS = listOf(0L, 200L, 1000L, 5000L)

/** What a person can do on the Break it screen. */
class BreakActions(
    /** Goes back. */
    val back: () -> Unit = {},
    /** Loses some of 100 packets. */
    val lose: (Int) -> Unit = {},
    /** Holds every packet back. */
    val slowDown: (Long) -> Unit = {},
    /** Makes one trouble. */
    val cause: (Trouble) -> Unit = {},
)

/** Trouble on purpose, all of it real: it happens to the packets of this session, on this phone. */
@Composable
fun BreakScreen(
    view: SessionView,
    actions: BreakActions,
) {
    val work = view.work
    Page {
        block { BackRow(actions.back) }
        block { Title("Break it") }
        block { Note("The app gets in the way of its own packets. The device cannot tell it from a bad connection.") }
        block {
            Labelled("Lose messages") {
                Choices(listOf("None", "10%", "30%", "50%"), LOSSES.indexOf(work.losePercent), { actions.lose(LOSSES[it]) })
            }
        }
        block {
            Labelled("Slow everything down") {
                Choices(listOf("No", "0.2 s", "1 s", "5 s"), DELAYS.indexOf(work.delayMs), { actions.slowDown(DELAYS[it]) })
            }
        }
        block { Troubles(view, actions.cause) }
        if (!view.isOpen) block { Note("The session is not open, so there is nothing to break now.") }
        if (work.troubles.isNotEmpty()) block { Heading("What happened") }
        work.troubles.forEachIndexed { at, result ->
            item {
                GroupRow(
                    index = at,
                    count = work.troubles.size,
                    title = result.trouble.title,
                    info = result.words,
                    least = 64.dp,
                    trailing = { Pill(if (result.well) "As it should" else "Look at this", result.well) },
                )
            }
        }
    }
}

@Composable
private fun Labelled(
    label: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading(label)
        content()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Troubles(
    view: SessionView,
    onCause: (Trouble) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (pair in Trouble.entries.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (trouble in pair) {
                    Button(
                        onClick = { onCause(trouble) },
                        shapes = ButtonDefaults.shapes(RoundedCornerShape(28.dp), RoundedCornerShape(16.dp)),
                        modifier = Modifier.weight(1f).height(84.dp),
                        enabled = view.isOpen && !view.work.busy,
                        colors = ButtonDefaults.buttonColors(colors.primaryContainer, colors.onPrimaryContainer),
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        if (view.work.causing == trouble) {
                            LoadingIndicator(Modifier.size(32.dp), colors.onPrimaryContainer)
                        } else {
                            Text(trouble.title, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
}

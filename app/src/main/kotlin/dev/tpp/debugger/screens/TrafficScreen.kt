package dev.tpp.debugger.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.health.Health
import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.log.LogEvent
import dev.tpp.debugger.engine.log.Tone
import dev.tpp.debugger.engine.wire.Way
import dev.tpp.debugger.model.Filter
import dev.tpp.debugger.model.SessionView
import dev.tpp.debugger.model.TrafficState
import dev.tpp.debugger.theme.Mono
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.Choices
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.TargetChip
import dev.tpp.debugger.ui.block
import dev.tpp.debugger.ui.clockOf

/** What a person can do on the Traffic screen. */
class TrafficActions(
    /** Opens the targets. */
    val targets: () -> Unit = {},
    /** Opens one event. */
    val open: (Long) -> Unit = {},
    /** Puts a mark into the list. */
    val mark: () -> Unit = {},
    /** Saves everything and opens the share sheet. */
    val share: () -> Unit = {},
)

/** Everything that was sent and received, newest first. */
@Composable
fun TrafficScreen(
    view: SessionView,
    state: TrafficState,
    actions: TrafficActions,
) {
    val shown = remember(view.events, state.query, state.filter, state.frozen) { state.shown(view.events) }
    Page {
        block("target") { TargetChip(view.name, view.carrier, actions.targets) }
        block("search") { SearchField(state) }
        block("actions") { Actions(state, view.events, actions) }
        block("filter") {
            Choices(Filter.entries.map(Filter::label), state.filter.ordinal, { state.filter = Filter.entries[it] })
        }
        if (shown.isEmpty()) {
            block("nothing") { Note(if (view.events.isEmpty()) "Nothing was sent or received yet." else "Nothing matches. Try another word or filter.") }
        }
        itemsIndexed(shown, key = { _, event -> event.id }) { at, event -> EventRow(at, shown.size, event) { actions.open(event.id) } }
    }
}

@Composable
private fun SearchField(state: TrafficState) {
    val colors = MaterialTheme.colorScheme
    TextField(
        value = state.query,
        onValueChange = { state.query = it },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search" },
        placeholder = { Text("Find a message, field or value") },
        leadingIcon = { Icon(AppIcons.Search, null) },
        trailingIcon = {
            if (state.query.isNotEmpty()) IconButton({ state.query = "" }) { Icon(AppIcons.Cross, "Clear the search") }
        },
        singleLine = true,
        shape = CircleShape,
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = colors.surfaceContainerHigh,
                unfocusedContainerColor = colors.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
    )
}

@Composable
private fun EventRow(
    at: Int,
    count: Int,
    event: LogEvent,
    onOpen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    GroupRow(
        index = at,
        count = count,
        title = event.name,
        info = event.says,
        mono = event.kind != EventKind.SESSION && event.entry != null,
        least = 56.dp,
        onClick = onOpen,
        leading = {
            val icon =
                when {
                    event.tone == Tone.BAD -> AppIcons.Cross
                    event.way == Way.RECEIVED -> AppIcons.Received
                    event.way == Way.SENT -> AppIcons.Sent
                    event.name == "Mark" -> AppIcons.Flag
                    else -> AppIcons.Session
                }
            val words =
                when (event.way) {
                    Way.RECEIVED -> "Received"
                    Way.SENT -> "Sent"
                    null -> null
                }
            Icon(icon, words, tint = if (event.tone == Tone.BAD) colors.error else colors.onSurfaceVariant)
        },
        trailing = { Text(clockOf(event.atMs), style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono)) },
    )
}

/** Stop the list, mark a moment, and share everything. */
@Composable
private fun Actions(
    state: TrafficState,
    events: List<LogEvent>,
    actions: TrafficActions,
) {
    val colors = MaterialTheme.colorScheme
    val paused = state.frozen != null
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = { state.frozen = if (paused) null else events },
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(colors.primaryContainer, colors.onPrimaryContainer),
        ) {
            Icon(if (paused) AppIcons.Play else AppIcons.Pause, null, Modifier.size(20.dp))
            Text(if (paused) "Resume" else "Pause", Modifier.padding(start = 8.dp))
        }
        FilledTonalIconButton(actions.mark, Modifier.size(56.dp, 48.dp)) { Icon(AppIcons.Flag, "Mark this moment") }
        FilledTonalIconButton(actions.share, Modifier.size(56.dp, 48.dp)) { Icon(AppIcons.Share, "Save and share this recording") }
    }
}

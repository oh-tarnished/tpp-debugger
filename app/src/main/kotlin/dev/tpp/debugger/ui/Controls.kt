package dev.tpp.debugger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.theme.Mono

/** One of [options] is chosen. Two fit beside each other; more get the room that their names need, on as many lines as it takes. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NameChoices(
    options: List<String>,
    chosen: Int,
    onChoose: (Int) -> Unit,
) {
    if (options.size <= 2) return Choices(options, chosen, onChoose)
    val colors = MaterialTheme.colorScheme
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { at, option ->
            ToggleButton(
                checked = at == chosen,
                onCheckedChange = { onChoose(at) },
                modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.RadioButton },
                colors = ToggleButtonDefaults.colors(colors.surfaceContainerHigh, colors.onSurface),
            ) {
                Text(option, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** A connected button group: exactly one of [options] is chosen. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Choices(
    options: List<String>,
    chosen: Int,
    onChoose: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { at, option ->
            ToggleButton(
                checked = at == chosen,
                onCheckedChange = { onChoose(at) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { role = Role.RadioButton },
                shapes =
                    when (at) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                colors = ToggleButtonDefaults.colors(colors.surfaceContainerHigh, colors.onSurface),
                contentPadding = PaddingValues(horizontal = 6.dp),
            ) {
                Text(option, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** The one big action of a card. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    quiet: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.heightIn(min = 56.dp),
        enabled = enabled,
        colors =
            if (quiet) {
                ButtonDefaults.buttonColors(colors.surfaceContainerHigh, colors.onSurface)
            } else {
                ButtonDefaults.buttonColors()
            },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
    }
}

/** What is being debugged, on top of the screens about it; a tap opens the targets. */
@Composable
fun TargetChip(
    name: String,
    carrier: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = RoundedCornerShape(26.dp), color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.height(52.dp).padding(8.dp, 0.dp, 18.dp, 0.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(colors.primaryContainer, CircleShape), Alignment.Center) {
                Icon(AppIcons.Board, "Target", Modifier.size(20.dp), colors.onPrimaryContainer)
            }
            Text(name, Modifier.weight(1f), color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall.copy(fontFamily = Mono))
            Text(carrier, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** A name on the left and its value on the right. */
@Composable
fun PairRow(
    name: String,
    value: String,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Note(name, Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

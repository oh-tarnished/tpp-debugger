package dev.tpp.debugger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.theme.Mono

/** The shapes of the design: 28 at the ends of a group and 8 between its rows. */
private val Outer = 28.dp
private val Inner = 8.dp

private fun rowShape(
    index: Int,
    count: Int,
): RoundedCornerShape {
    val top = if (index == 0) Outer else Inner
    val bottom = if (index == count - 1) Outer else Inner
    return RoundedCornerShape(top, top, bottom, bottom)
}

/**
 * One row of a group, a segmented list item of Material 3.
 *
 * @param index its place in the group
 * @param count how many rows the group has
 * @param title the first line
 * @param info the second line, or an empty text
 * @param mono whether the title is a name of a contract or a device
 * @param selected whether it is the chosen one
 * @param onClick what a tap does, or null
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GroupRow(
    index: Int,
    count: Int,
    title: String,
    info: String = "",
    mono: Boolean = false,
    selected: Boolean = false,
    least: Dp = 76.dp,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val base = ListItemDefaults.segmentedShapes(index, count)
    val shapes = base.copy(shape = rowShape(index, count), selectedShape = rowShape(index, count))
    val container = if (selected) colors.secondaryContainer else colors.surfaceContainer
    val tint = ListItemDefaults.segmentedColors(containerColor = container, disabledContainerColor = container)
    val supporting: (@Composable () -> Unit)? =
        if (info.isEmpty()) null else ({ Text(info, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) })
    val text: @Composable () -> Unit = { Text(title, color = colors.onSurface, style = if (mono) monoTitle() else MaterialTheme.typography.titleMedium) }
    val gap = Modifier.padding(bottom = if (index == count - 1) BlockGap else ListItemDefaults.SegmentedGap).heightIn(min = least)
    val padding = PaddingValues(16.dp, 12.dp)
    if (onClick == null) {
        SegmentedListItem(
            shapes = shapes,
            modifier = gap,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            verticalAlignment = Alignment.CenterVertically,
            colors = tint,
            contentPadding = padding,
            content = text,
        )
    } else {
        SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            modifier = gap,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            verticalAlignment = Alignment.CenterVertically,
            colors = tint,
            contentPadding = padding,
            content = text,
        )
    }
}

/** The style of a name in a row. */
@Composable
fun monoTitle(): TextStyle = MaterialTheme.typography.titleSmall.copy(fontFamily = Mono)

/** An icon on its tile, at the start of a row; it is brighter in a [selected] row. */
@Composable
fun IconTile(
    icon: ImageVector,
    selected: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val (back, front) = if (selected) colors.primaryContainer to colors.onPrimaryContainer else colors.secondaryContainer to colors.onSecondaryContainer
    Box(Modifier.size(48.dp).background(back, RoundedCornerShape(16.dp)), Alignment.Center) {
        Icon(icon, null, tint = front)
    }
}

/** A small state in words: [good] is green, false is red, null is plain. */
@Composable
fun Pill(
    text: String,
    good: Boolean? = null,
) {
    val colors = MaterialTheme.colorScheme
    val (back, front) =
        when (good) {
            true -> colors.tertiaryContainer to colors.onTertiaryContainer
            false -> colors.errorContainer to colors.onErrorContainer
            null -> colors.surfaceContainerHigh to colors.onSurfaceVariant
        }
    Text(
        text,
        Modifier.background(back, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 5.dp),
        color = front,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelMedium,
    )
}

/** Pairs of a name and a value, in one card. */
@Composable
fun Pairs(pairs: List<Pair<String, String>>) {
    Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(Outer)).padding(16.dp, 8.dp)) {
        for ((name, value) in pairs) PairRow(name, value)
    }
}

package dev.tpp.debugger.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.health.Bar

private val BarWidth = 7.dp

/** The messages of the last minute, one bar for 2.5 seconds; the bars where something was wrong are red. */
@Composable
fun Arrivals(bars: List<Bar>) {
    val colors = MaterialTheme.colorScheme
    val total = bars.sumOf(Bar::messages)
    val bad = bars.count(Bar::bad)
    val says = "$total messages in the last minute" + if (bad > 0) ", problems at $bad moments" else ""
    Column(
        Modifier.fillMaxWidth().background(colors.surfaceContainer, RoundedCornerShape(28.dp)).padding(20.dp),
        Arrangement.spacedBy(14.dp),
    ) {
        Row {
            Text("Messages arriving", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Text("Last minute", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Canvas(Modifier.fillMaxWidth().height(88.dp).semantics { contentDescription = says }) {
            val most = maxOf(1, bars.maxOfOrNull(Bar::messages) ?: 1)
            val thick = BarWidth.toPx()
            val step = (size.width - thick) / maxOf(1, bars.size - 1)
            bars.forEachIndexed { at, bar ->
                val x = thick / 2 + step * at
                val tall = (size.height - thick) * bar.messages / most
                val color = if (bar.bad) colors.error else if (bar.messages == 0) colors.outlineVariant else colors.primary
                val bottom = size.height - thick / 2
                drawLine(color, Offset(x, bottom), Offset(x, bottom - tall), thick, StrokeCap.Round)
            }
        }
    }
}

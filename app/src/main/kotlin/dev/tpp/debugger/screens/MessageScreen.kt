package dev.tpp.debugger.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.contract.DecodedField
import dev.tpp.debugger.engine.contract.hex
import dev.tpp.debugger.engine.log.LogEvent
import dev.tpp.debugger.engine.log.Tone
import dev.tpp.debugger.engine.wire.Way
import dev.tpp.debugger.theme.Mono
import dev.tpp.debugger.ui.BackRow
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.Heading
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Pairs
import dev.tpp.debugger.ui.block
import dev.tpp.debugger.ui.clockOf
import dev.tpp.debugger.ui.monoTitle

private const val SHOWN = 256
private const val HALF = 128

/** One event: what it says, its bytes, its fields and how it travelled. */
@Composable
fun MessageScreen(
    event: LogEvent?,
    canRepeat: Boolean,
    onBack: () -> Unit,
    onRepeat: () -> Unit,
    onCopy: () -> Unit,
) {
    if (event == null) {
        Page {
            block { BackRow(onBack) }
            block { Note("This event is not kept any more. The app keeps the last 2000.") }
        }
        return
    }
    val fields = event.decoded?.fields.orEmpty().filterNot(DecodedField::group)
    var chosen by rememberSaveable(event.id) { mutableIntStateOf(0) }
    val field = fields.getOrNull(chosen)
    Page {
        block { BackRow(onBack, whenOf(event)) }
        block { Headline(event) }
        val payload = event.payload
        if (payload != null && payload.isNotEmpty()) block { Bytes(payload, field) }
        fields.forEachIndexed { at, one ->
            item { FieldRow(at, fields.size, one, at == chosen) { chosen = at } }
        }
        if (event.facts.isNotEmpty()) {
            block { Heading("How it travelled") }
            block { Pairs(event.facts.map { it.name to it.value }) }
        }
        block {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canRepeat) BigButton("Send it again", onRepeat, Modifier.weight(1f))
                BigButton("Copy", onCopy, Modifier.weight(1f), quiet = true)
            }
        }
    }
}

private fun whenOf(event: LogEvent): String =
    when (event.way) {
        Way.RECEIVED -> "Received at "
        Way.SENT -> "Sent at "
        null -> "At "
    } + clockOf(event.atMs)

/** The event as text for the clipboard. */
fun textOf(event: LogEvent): String =
    buildString {
        appendLine("${event.name}: ${event.says}")
        event.payload?.let { appendLine(hex(it)) }
        event.decoded?.fields.orEmpty().filterNot(DecodedField::group).forEach { appendLine("${it.name} = ${it.value}") }
        event.facts.forEach { appendLine("${it.name}: ${it.value}") }
    }.trim()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Headline(event: LogEvent) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            event.says,
            Modifier.semantics { heading() },
            color = if (event.tone == Tone.BAD) colors.error else colors.onSurface,
            style = MaterialTheme.typography.headlineLargeEmphasized,
        )
        Text(event.name, color = colors.onSurfaceVariant, style = monoTitle())
        if (event.onPurpose) Note("The app caused this on purpose, in a test or in Break it.")
    }
}

@Composable
private fun Bytes(
    payload: ByteArray,
    field: DecodedField?,
) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(32.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(14.dp)) {
            Text("What was sent, ${payload.size} bytes", style = MaterialTheme.typography.titleLarge)
            FlowRow(
                Modifier.semantics { contentDescription = hex(payload.copyOf(minOf(payload.size, SHOWN))) },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                payload.take(SHOWN).forEachIndexed { at, byte -> ByteCell(byte, field != null && at >= field.start && at < field.end) }
            }
            if (payload.size > SHOWN) Text("And ${payload.size - SHOWN} more. Copy shows all of them.")
            val note =
                when {
                    field == null -> "The contract does not name these bytes."
                    field.end == field.start -> "${field.name} took no bytes: it was not sent."
                    else -> "The dark bytes hold ${field.name}. Tap a field to find its bytes."
                }
            Text(note, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ByteCell(
    byte: Byte,
    dark: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val back = if (dark) colors.onPrimaryContainer else colors.onPrimaryContainer.copy(alpha = 0.1f)
    Box(
        Modifier
            .size(35.dp, 40.dp)
            .background(back, RoundedCornerShape(if (dark) 18.dp else 8.dp))
            .clearAndSetSemantics { },
        Alignment.Center,
    ) {
        Text(
            "%02X".format((byte.toInt() + 2 * HALF) % (2 * HALF)),
            color = if (dark) colors.primaryContainer else colors.onPrimaryContainer,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono),
        )
    }
}

@Composable
private fun FieldRow(
    at: Int,
    count: Int,
    field: DecodedField,
    chosen: Boolean,
    onChoose: () -> Unit,
) {
    GroupRow(
        index = at,
        count = count,
        title = field.name,
        info = field.note,
        mono = true,
        selected = chosen,
        least = 64.dp,
        onClick = onChoose,
        trailing = { Text(field.value, Modifier.widthIn(max = 160.dp), color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium) },
    )
}

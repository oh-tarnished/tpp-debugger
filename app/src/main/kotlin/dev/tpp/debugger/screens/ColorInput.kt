package dev.tpp.debugger.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.contract.ColorFields
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.monoTitle
import kotlin.math.roundToInt

private const val LAST_HUE = 359
private const val FULL = 100
private const val HUE_STOPS = 6
private const val STOP = 60f
private const val HALF_STOP = 15

/** The names of the hues, each 30 degrees after the one before. */
private val HUES = listOf("Red", "Orange", "Yellow", "Lime", "Green", "Mint", "Cyan", "Azure", "Blue", "Violet", "Magenta", "Pink")

/** The colors with a button: the name and the hue; White has none. */
private val BUTTONS = listOf("Red" to 0, "Orange" to 30, "Yellow" to 60, "Green" to 120, "Cyan" to 180, "Blue" to 240, "Violet" to 270, "Pink" to 330, "White" to null)

/** The color of a hue in words, for a person who does not see it. */
internal fun nameOfHue(hue: Int): String = HUES[(hue + HALF_STOP) / (HALF_STOP * 2) % HUES.size]

/**
 * A color, chosen with sliders or by its name, in place of three numbers. [values] are the texts of the form;
 * [onChange] takes a path and its new text, and [onMoved] runs after each change that a person made.
 */
@Composable
fun ColorInput(
    fields: ColorFields,
    values: Map<String, String>,
    onChange: (String, String) -> Unit,
    onMoved: () -> Unit,
) {
    fun number(
        path: String,
        most: Int,
    ) = (values[path]?.toIntOrNull() ?: 0).coerceIn(0, most)

    val hue = number(fields.hue.path, LAST_HUE)
    val saturation = number(fields.saturation.path, FULL)
    val brightness = number(fields.brightness.path, FULL)
    val shown = Color.hsv(hue.toFloat(), saturation / FULL.toFloat(), 1f)

    fun set(
        path: String,
        value: Int,
    ) {
        onChange(path, value.toString())
        onMoved()
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(shown, CircleShape))
            Column {
                Text(if (saturation == 0) "White" else nameOfHue(hue), style = MaterialTheme.typography.titleLarge)
                Note("Hue $hue°, strength $saturation %, brightness $brightness %")
            }
        }
        val rainbow = Brush.horizontalGradient(List(HUE_STOPS + 1) { Color.hsv(it * STOP % (HUE_STOPS * STOP), 1f, 1f) })
        ColorSlider("Hue", hue, LAST_HUE, nameOfHue(hue), rainbow) { set(fields.hue.path, it) }
        val strength = Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue.toFloat(), 1f, 1f)))
        ColorSlider("Strength", saturation, FULL, "$saturation percent", strength) { set(fields.saturation.path, it) }
        val light = Brush.horizontalGradient(listOf(Color.Black, shown))
        ColorSlider("Brightness", brightness, FULL, "$brightness percent", light) { set(fields.brightness.path, it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, at) in BUTTONS) {
                val chosen = if (at == null) saturation == 0 else saturation > 0 && hue == at
                FilterChip(
                    selected = chosen,
                    onClick = {
                        if (at != null) onChange(fields.hue.path, at.toString())
                        set(fields.saturation.path, if (at == null) 0 else FULL)
                    },
                    label = { Text(name) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}

/** One number of the color as a slider whose track shows what each place gives; [says] is for a screen reader. */
@Composable
private fun ColorSlider(
    name: String,
    value: Int,
    most: Int,
    says: String,
    track: Brush,
    onMove: (Int) -> Unit,
) {
    val state = remember(most) { SliderState(value.toFloat(), 0, 0f..most.toFloat()) }
    if (state.value.roundToInt() != value) state.value = value.toFloat()
    Column {
        Text(name, style = monoTitle())
        Slider(
            state = state,
            onValueChange = { moved -> moved.roundToInt().let { if (it != value) onMove(it) } },
            modifier =
                Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                    contentDescription = name
                    stateDescription = says
                },
            track = { Box(Modifier.fillMaxWidth().height(20.dp).background(track, RoundedCornerShape(10.dp))) },
        )
    }
}

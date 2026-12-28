package dev.tpp.debugger.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.BackRow
import dev.tpp.debugger.ui.Choices
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.IconTile
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Pill
import dev.tpp.debugger.ui.Title
import dev.tpp.debugger.ui.block

private class Example(
    val title: String,
    val info: String,
    val state: String,
)

private val FIRMWARE =
    listOf(
        Example("Blink", "One LED, switched from anywhere", "Written"),
        Example("Mood light", "Colour, brightness and fade", "Planned"),
        Example("Build light", "Shows whether a build passed", "Planned"),
        Example("Phone light", "The LED from Android or iPhone", "Planned"),
        Example("Desk dial", "Needs a knob", "Planned"),
        Example("Room sensor", "Needs a temperature sensor", "Planned"),
        Example("Plant waterer", "Needs a moisture sensor and pump", "Planned"),
        Example("Parking sensor", "Runs on a battery", "Designed"),
    )

/** The examples of The Protobuf Project. Only the Thermometer can be opened: the app has its contract. */
@Composable
fun ExamplesScreen(
    onBack: () -> Unit,
    onThermometer: () -> Unit,
) {
    var group by rememberSaveable { mutableIntStateOf(0) }
    Page {
        block { BackRow(onBack) }
        block { Title("Examples") }
        block { Choices(listOf("Link", "Firmware"), group, { group = it }) }
        if (group == 0) {
            item {
                GroupRow(
                    index = 0,
                    count = 2,
                    title = "Thermometer",
                    info = "Live readings and calls. Tap to look for the board",
                    onClick = onThermometer,
                    leading = { IconTile(AppIcons.Board) },
                    trailing = { Pill("Ready", true) },
                )
            }
            item {
                GroupRow(1, 2, "File transfer", "Send a file, lose the link, carry on", leading = { IconTile(AppIcons.Save) }, trailing = { Pill("Idea") })
            }
        } else {
            FIRMWARE.forEachIndexed { at, example ->
                item { GroupRow(at, FIRMWARE.size, example.title, example.info, trailing = { Pill(example.state) }) }
            }
            block { Note("The app cannot open these yet. They are listed with their state.") }
        }
    }
}

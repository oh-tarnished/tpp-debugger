package dev.tpp.debugger.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.firmware.Attempt
import dev.tpp.debugger.engine.firmware.Doing
import dev.tpp.debugger.engine.firmware.FirmwareRelease
import dev.tpp.debugger.engine.firmware.FirmwareView
import dev.tpp.debugger.engine.firmware.Stage
import dev.tpp.debugger.model.ReleasePart
import dev.tpp.debugger.model.ReleaseView
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.BackRow
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.Heading
import dev.tpp.debugger.ui.IconTile
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Pairs
import dev.tpp.debugger.ui.Pill
import dev.tpp.debugger.ui.Title
import dev.tpp.debugger.ui.block
import dev.tpp.debugger.ui.monoTitle

/** What a person must know before they use the tool. */
const val NEVER_ON_A_BOARD: String = "This tool was tested with a pretend board on a computer, and never with a real one. Have a cable ready that can write the old firmware."

/** What the Firmware update screen shows. */
class FirmwareScreenView(
    /** The name of the target. */
    val name: String,
    /** What the target speaks. */
    val contract: String,
    /** Whether that contract can update firmware. */
    val fits: Boolean,
    /** Whether the session is open. */
    val isOpen: Boolean,
    /** What the board says. */
    val firmware: FirmwareView = FirmwareView(),
    /** The files that were chosen. */
    val files: ReleaseView = ReleaseView(),
)

/** What a person can do on the Firmware update screen. */
class FirmwareActions(
    /** Goes back. */
    val back: () -> Unit = {},
    /** Lets the person choose a file. */
    val choose: (ReleasePart) -> Unit = {},
    /** Sends the release, or the rest of it. */
    val send: (FirmwareRelease) -> Unit = {},
    /** Stops sending. */
    val stop: () -> Unit = {},
    /** Asks the person about a step. */
    val step: (FirmwareStep) -> Unit = {},
)

/** The firmware of the board: what runs, what is on its way, and what was before. */
@Composable
fun FirmwareScreen(
    view: FirmwareScreenView,
    actions: FirmwareActions,
) {
    Page {
        block { BackRow(actions.back) { Text(view.name, style = monoTitle()) } }
        block { Title("Firmware update") }
        block { Note(NEVER_ON_A_BOARD) }
        if (view.fits) {
            update(view, actions)
        } else {
            block { Note("The board must speak the contract Updates (updates.proto) and no other on this link. This target speaks ${view.contract}, so its firmware cannot be updated here.") }
        }
    }
}

private fun LazyListScope.update(
    view: FirmwareScreenView,
    actions: FirmwareActions,
) {
    val firmware = view.firmware
    firmware.board?.let { board ->
        block("board") { Pairs(listOf("Runs now" to board.version, "Stays after a restart" to if (board.kept) "Yes" else "No, on trial", "Room for an image" to sizeOf(board.room))) }
    }
    if (firmware.board == null && firmware.problem == null) block("asking") { Note(if (view.isOpen) "Asking the board" else "The board is not connected now.") }
    firmware.attempt?.let { attempt -> block("stage") { StageCard(attempt, firmware, view.isOpen, actions.step, actions.stop) } }
    problem(firmware.problem)
    val open = firmware.attempt?.takeIf { !it.stage.ended }
    if (firmware.doing != Doing.SENDING && (open == null || open.stage == Stage.SENDING)) files(view, open, actions)
    if (firmware.history.isNotEmpty()) {
        block { Heading("What the board remembers") }
        firmware.history.forEachIndexed { at, attempt -> item { PastRow(at, firmware.history.size, attempt) } }
    }
    block { Note("The app holds no key and does not check the signature. The board does, and takes only what its maker signed.") }
}

private fun LazyListScope.files(
    view: FirmwareScreenView,
    open: Attempt?,
    actions: FirmwareActions,
) {
    val files = view.files
    block { Heading(if (open == null) "New version" else "The rest of it") }
    ReleasePart.entries.forEachIndexed { at, part ->
        item(part) {
            val name = files.names[part]
            GroupRow(
                index = at,
                count = ReleasePart.entries.size,
                title = part.title,
                info = name ?: part.hint,
                selected = name != null,
                least = 88.dp,
                onClick = { actions.choose(part) },
                leading = { IconTile(if (name == null) AppIcons.File else AppIcons.Check, name != null) },
                trailing = { Icon(AppIcons.Next, null) },
            )
        }
    }
    problem(files.problem)
    val release = files.release ?: return
    val facts = listOf("Version" to release.version, "Size" to sizeOf(release.size), "Signed with key" to release.keyId.toString(), "SHA-256 begins" to release.fingerprint)
    block("release") { Pairs(facts + listOfNotNull(release.needs?.let { "Needs at least" to it })) }
    block("send") {
        val word = if (open?.fingerprint == release.fingerprint) "Send the rest" else "Send to the board"
        val free = view.firmware.doing == null || view.firmware.doing == Doing.LOOKING
        BigButton(word, { actions.send(release) }, Modifier.fillMaxWidth(), enabled = view.isOpen && free)
    }
    block { Note("Sending does not install it. The app asks you before.") }
}

private fun LazyListScope.problem(text: String?) {
    if (text == null) return
    block { Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge) }
}

@Composable
private fun PastRow(
    at: Int,
    count: Int,
    attempt: Attempt,
) {
    val (word, good) =
        when (attempt.stage) {
            Stage.KEPT -> "Kept" to true
            Stage.WENT_BACK -> "Went back" to false
            Stage.FAILED -> "Failed" to false
            else -> "Open" to null
        }
    GroupRow(at, count, "${attempt.from} to ${attempt.to}", attempt.reason.orEmpty(), least = 64.dp, trailing = { Pill(word, good) })
}

/** Asks before [step] is done to the board. */
@Composable
fun AskFirmwareStep(
    step: FirmwareStep,
    attempt: Attempt,
    onYes: () -> Unit,
    onClose: () -> Unit,
) = AlertDialog(
    onDismissRequest = onClose,
    confirmButton = { TextButton(onYes) { Text(if (step == FirmwareStep.CANCEL) "Cancel the update" else step.word) } },
    dismissButton = { TextButton(onClose) { Text("Not now") } },
    title = { Text(step.question(attempt)) },
    text = { Text(step.meaning(attempt)) },
)

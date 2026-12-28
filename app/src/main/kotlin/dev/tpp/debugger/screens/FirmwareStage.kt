package dev.tpp.debugger.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.firmware.Attempt
import dev.tpp.debugger.engine.firmware.Board
import dev.tpp.debugger.engine.firmware.Doing
import dev.tpp.debugger.engine.firmware.FirmwareView
import dev.tpp.debugger.engine.firmware.Stage
import dev.tpp.debugger.ui.BigButton
import java.util.Locale

private const val KILO = 1024.0

/** [bytes] as a person reads them. */
fun sizeOf(bytes: Long): String =
    when {
        bytes < KILO -> "$bytes bytes"
        bytes < KILO * KILO -> String.format(Locale.ENGLISH, "%.1f KB", bytes / KILO)
        else -> String.format(Locale.ENGLISH, "%.1f MB", bytes / KILO / KILO)
    }

/** What a person can do about an update, with the question that the app asks first. */
enum class FirmwareStep(
    /** The words on the button. */
    val word: String,
) {
    /** Start the new version. */
    INSTALL("Install"),

    /** Let the new version stay. */
    KEEP("Keep it"),

    /** Start the old version again. */
    GO_BACK("Go back"),

    /** End an update that was not installed. */
    CANCEL("Cancel this update"),
    ;

    /** The question about [attempt]. */
    fun question(attempt: Attempt): String =
        when (this) {
            INSTALL -> "Install ${attempt.to}?"
            KEEP -> "Keep ${attempt.to}?"
            GO_BACK -> "Go back to ${attempt.from}?"
            CANCEL -> "Cancel this update?"
        }

    /** What happens after a yes. */
    fun meaning(attempt: Attempt): String =
        when (this) {
            INSTALL -> "The board restarts now and runs ${attempt.to} on trial. What it controls stops meanwhile, so do this only when nothing can break."
            KEEP -> "${attempt.to} stays, also after a restart. The app cannot bring ${attempt.from} back then."
            GO_BACK -> "The board restarts now and runs ${attempt.from}. What it controls stops meanwhile."
            CANCEL -> "The board forgets the ${sizeOf(attempt.offset)} that it has of ${attempt.to}. ${attempt.from} goes on running."
        }
}

private class Words(
    val title: String,
    val text: String,
    val steps: List<FirmwareStep> = emptyList(),
)

private fun wordsFor(
    attempt: Attempt,
    board: Board?,
    sending: Boolean,
): Words {
    val (to, from) = attempt.to to attempt.from
    val share = "${sizeOf(attempt.offset)} of ${sizeOf(attempt.size)}"
    return when (attempt.stage) {
        Stage.SENDING ->
            if (sending) {
                Words("Sending $to", "The board has $share. $from goes on running.")
            } else {
                Words("$to is not complete", "The board has $share. Choose the same two files, and sending goes on from there.", listOf(FirmwareStep.CANCEL))
            }
        Stage.CHECKING -> Words("The board checks $to", "It has the whole image.")
        Stage.READY -> Words("$to is ready", "The board has checked it. $from goes on running until you install it.", listOf(FirmwareStep.INSTALL, FirmwareStep.CANCEL))
        Stage.RESTARTING -> Words("The board starts $to", "It is away for a moment.")
        Stage.TRIAL ->
            if (board?.asksPhone != false) {
                Words("$to runs on trial", "See whether the board does what it should. After a restart, $from runs again.", listOf(FirmwareStep.KEEP, FirmwareStep.GO_BACK))
            } else {
                Words("$to runs on trial", "The board decides alone whether it stays.", listOf(FirmwareStep.GO_BACK))
            }
        Stage.KEPT -> Words("$to is there to stay", "The last update worked.")
        Stage.WENT_BACK -> Words("The board went back to $from", attempt.reason ?: "The board gives no reason.")
        Stage.FAILED -> Words("$to was not installed", attempt.reason ?: "The board gives no reason.")
        Stage.UNKNOWN -> Words("An update that the app cannot read", "The board may have newer software than this app.")
    }
}

/** Where the latest update is, and what a person can do about it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StageCard(
    attempt: Attempt,
    view: FirmwareView,
    isOpen: Boolean,
    onStep: (FirmwareStep) -> Unit,
    onStop: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sending = view.doing == Doing.SENDING
    // After a yes, the board may read the whole image once more before it says that it restarts.
    val installing = view.doing == Doing.INSTALLING && attempt.stage == Stage.READY
    val words = wordsFor(if (installing) attempt.copy(stage = Stage.RESTARTING) else attempt, view.board, sending)
    val busy = view.doing != null && view.doing != Doing.LOOKING
    Surface(shape = RoundedCornerShape(36.dp), color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(14.dp)) {
            Text(words.title, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.headlineSmall)
            Text(words.text, style = MaterialTheme.typography.bodyLarge)
            if (attempt.stage == Stage.SENDING && attempt.size > 0) {
                LinearWavyProgressIndicator(
                    progress = { attempt.offset.toFloat() / attempt.size },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "How much the board has" },
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest,
                )
            }
            if (view.bytesPerSecond > 0) Text("${sizeOf(view.bytesPerSecond)} a second", style = MaterialTheme.typography.bodyMedium)
            if (sending) {
                BigButton("Stop sending", onStop, Modifier.fillMaxWidth(), quiet = true)
            } else {
                words.steps.forEachIndexed { at, step -> BigButton(step.word, { onStep(step) }, Modifier.fillMaxWidth(), isOpen && !busy, quiet = at > 0) }
            }
            if (!isOpen) Text("The board is not connected now.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

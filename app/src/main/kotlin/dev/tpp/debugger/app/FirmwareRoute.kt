package dev.tpp.debugger.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tpp.debugger.engine.firmware.Attempt
import dev.tpp.debugger.engine.firmware.Stage
import dev.tpp.debugger.engine.firmware.speaksUpdates
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.model.ReleasePart
import dev.tpp.debugger.model.SessionHolder
import dev.tpp.debugger.screens.AskFirmwareStep
import dev.tpp.debugger.screens.FirmwareActions
import dev.tpp.debugger.screens.FirmwareScreen
import dev.tpp.debugger.screens.FirmwareScreenView
import dev.tpp.debugger.screens.FirmwareStep
import kotlinx.coroutines.delay

/** The time between two looks at a board that does something by itself. */
private const val LOOK_AGAIN_MS = 2000L

/** The firmware of the board of [holder]. */
@Composable
fun FirmwareRoute(
    model: DebuggerModel,
    holder: SessionHolder,
    isOpen: Boolean,
) {
    val firmware = holder.firmware
    val view by firmware.view.collectAsStateWithLifecycle()
    val files by model.release.view.collectAsStateWithLifecycle()
    val contract = holder.session.contract
    val fits = remember(contract) { speaksUpdates(contract) }
    var asked by rememberSaveable { mutableStateOf(ReleasePart.IMAGE) }
    var question by remember { mutableStateOf<Pair<FirmwareStep, Attempt>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { model.release.choose(asked, it) } }
    LaunchedEffect(firmware, isOpen, fits) {
        if (!isOpen || !fits) return@LaunchedEffect
        firmware.look()
        while (true) {
            delay(LOOK_AGAIN_MS)
            val stage = firmware.view.value.attempt?.stage
            if (stage == Stage.SENDING || stage?.moves == true) firmware.look()
        }
    }
    FirmwareScreen(
        view = FirmwareScreenView(holder.session.target.name, contract.title, fits, isOpen, view, files),
        actions =
            FirmwareActions(
                back = model.navigator::back,
                choose = {
                    asked = it
                    // Android knows no type for these files, so the picker shows all of them.
                    picker.launch(arrayOf("*/*"))
                },
                send = firmware::send,
                stop = firmware::stop,
                step = { step -> question = view.attempt?.let { step to it } },
            ),
    )
    val (step, attempt) = question ?: return
    // The question is about what the person saw, so it goes away when the update moved on meanwhile.
    if (view.attempt?.id != attempt.id || view.attempt?.stage != attempt.stage) {
        question = null
        return
    }
    AskFirmwareStep(
        step = step,
        attempt = attempt,
        onYes = {
            question = null
            when (step) {
                FirmwareStep.INSTALL -> firmware.install(attempt)
                FirmwareStep.KEEP -> firmware.keep(attempt)
                FirmwareStep.GO_BACK -> firmware.goBack(attempt)
                FirmwareStep.CANCEL -> firmware.cancel(attempt)
            }
        },
        onClose = { question = null },
    )
}

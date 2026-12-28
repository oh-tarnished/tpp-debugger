package dev.tpp.debugger.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tpp.debugger.engine.health.Health
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.wire.Way
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.model.SessionHolder
import dev.tpp.debugger.model.SessionView
import dev.tpp.debugger.model.recording
import dev.tpp.debugger.screens.BreakActions
import dev.tpp.debugger.screens.BreakScreen
import dev.tpp.debugger.screens.CallActions
import dev.tpp.debugger.screens.CallsScreen
import dev.tpp.debugger.screens.DiagnoseScreen
import dev.tpp.debugger.screens.Diagnosis
import dev.tpp.debugger.screens.HealthActions
import dev.tpp.debugger.screens.HealthScreen
import dev.tpp.debugger.screens.MessageScreen
import dev.tpp.debugger.screens.TestsScreen
import dev.tpp.debugger.screens.ToolsScreen
import dev.tpp.debugger.screens.TrafficActions
import dev.tpp.debugger.screens.TrafficScreen
import dev.tpp.debugger.screens.textOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The screens about one session, with the session behind them. */
@Composable
fun SessionRoute(
    model: DebuggerModel,
    holder: SessionHolder,
    screen: Screen,
) {
    val view by holder.view.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val saving = rememberCoroutineScope()
    val navigator = model.navigator
    val targets = { navigator.open(Screen.Targets) }
    KeepScreenOn(view.isOpen)
    when (screen) {
        Screen.Health ->
            HealthScreen(
                view,
                HealthActions(
                    targets = targets,
                    problem = { navigator.open(Screen.Message(it)) },
                    diagnose = { navigator.open(Screen.Diagnose) },
                    key = { navigator.open(Screen.Encryption) },
                    disconnect = { model.disconnect(holder) },
                    again = { model.connectAgain(holder) },
                ),
            )
        Screen.Traffic ->
            TrafficScreen(
                view,
                holder.traffic,
                TrafficActions(
                    targets = targets,
                    open = { navigator.open(Screen.Message(it)) },
                    mark = holder::mark,
                    share = {
                        saving.launch {
                            val saved = withContext(Dispatchers.IO) { model.recordings.save(view.name, holder.recording()) }
                            context.startActivity(model.recordings.shareIntent(saved))
                        }
                    },
                ),
            )
        is Screen.Message -> MessageRoute(holder, view, screen.id, navigator::back)
        Screen.Calls -> CallsScreen(view, holder.form, CallActions(targets, holder::call, holder::follow))
        Screen.Tools -> ToolsScreen(view, targets, navigator::open)
        Screen.Tests -> TestsScreen(view, navigator::back, holder::toggleTests)
        Screen.Break -> BreakScreen(view, BreakActions(navigator::back, holder::lose, holder::slowDown, holder::cause))
        Screen.Encryption -> EncryptionRoute(model, holder)
        Screen.Firmware -> FirmwareRoute(model, holder, view.isOpen)
        Screen.Diagnose ->
            DiagnoseScreen(
                diagnosis = Diagnosis(view.name, model.finder.isOn, (view.status as? Status.Failed)?.problem?.status),
                onBack = navigator::back,
                onSettings = context::openBluetoothSettings,
                onAgain = {
                    model.connectAgain(holder)
                    navigator.open(Screen.Health)
                },
            )
        Screen.AddContract, Screen.Discover, Screen.Examples, Screen.Targets -> Unit
    }
}

@Composable
private fun MessageRoute(
    holder: SessionHolder,
    view: SessionView,
    id: Long,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    // The event is kept here too, so that it stays on the screen when the log forgets it.
    val kept = remember(id) { holder.session.log.find(id) }
    val event = view.events.firstOrNull { it.id == id } ?: kept
    val call = event != null && event.way == Way.SENT && event.payload != null && view.contract.calls.any { it.id == event.entry }
    MessageScreen(
        event = event,
        canRepeat = call && view.isOpen,
        onBack = onBack,
        onRepeat = { event?.let(holder::sendAgain) },
        onCopy = { event?.let { context.copy(textOf(it)) } },
    )
}

/** A dark phone lets the connection sleep, so the screen stays on while a session is open. */
@Composable
private fun KeepScreenOn(on: Boolean) {
    val window = LocalView.current
    DisposableEffect(window, on) {
        window.keepScreenOn = on
        onDispose { window.keepScreenOn = false }
    }
}

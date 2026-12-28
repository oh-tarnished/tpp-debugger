package dev.tpp.debugger.app

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.allowed
import dev.tpp.debugger.engine.health.Health
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.model.CONTRACTS
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.model.Recording
import dev.tpp.debugger.model.ScanStop
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.model.SessionHolder
import dev.tpp.debugger.screens.DeleteDialog
import dev.tpp.debugger.screens.DiscoverActions
import dev.tpp.debugger.screens.DiscoverScreen
import dev.tpp.debugger.screens.TargetRow
import dev.tpp.debugger.screens.TargetsActions
import dev.tpp.debugger.screens.TargetsScreen
import dev.tpp.debugger.screens.shortName

/** The Discover screen with the real search behind it. The search runs while the screen is seen. */
@Composable
fun DiscoverRoute(
    model: DebuggerModel,
    onAdd: () -> Unit,
) {
    val context = LocalContext.current
    val asker = rememberAsker()
    val found by model.finder.found.collectAsStateWithLifecycle()
    val addresses by model.addresses.all.collectAsStateWithLifecycle()
    LifecycleStartEffect(model) {
        model.finder.start(context.allows(BLUETOOTH_PERMISSIONS))
        onStopOrDispose { model.finder.stop() }
    }
    DiscoverScreen(
        found = found,
        addresses = addresses,
        actions =
            DiscoverActions(
                connect = { target, contract -> connectTo(model, context, asker, target, contract) },
                fix = { stop -> fix(stop, model, context, asker) },
                add = onAdd,
                examples = { model.navigator.open(Screen.Examples) },
            ),
    )
}

private fun fix(
    stop: ScanStop,
    model: DebuggerModel,
    context: Context,
    asker: Asker,
) {
    when (stop) {
        ScanStop.PERMISSION -> asker.ask(BLUETOOTH_PERMISSIONS) { if (it) model.finder.start(true) else context.openAppSettings() }
        ScanStop.OFF -> context.openBluetoothSettings()
        ScanStop.IDLE, ScanStop.REFUSED -> model.finder.start(context.allows(BLUETOOTH_PERMISSIONS))
        ScanStop.TOO_OLD -> Unit
    }
}

/** Starts a session with [target], after asking for the permission that its carrier needs. */
fun connectTo(
    model: DebuggerModel,
    context: Context,
    asker: Asker,
    target: Target,
    contract: Contract,
) {
    val needed = if (target.carrier == Carrier.UDP) NETWORK_PERMISSIONS else BLUETOOTH_PERMISSIONS
    asker.ask(needed) { allowed ->
        if (allowed) {
            model.connect(target, contract)
            model.navigator.open(Screen.Health)
        } else {
            Toast.makeText(context, "Android does not let the app reach this target until you allow it.", Toast.LENGTH_LONG).show()
        }
    }
}

/** The Targets screen with the sessions, the addresses and the recordings. */
@Composable
fun TargetsRoute(
    model: DebuggerModel,
    onAdd: () -> Unit,
) {
    val context = LocalContext.current
    val asker = rememberAsker()
    val sessions by model.sessions.collectAsStateWithLifecycle()
    val current by model.current.collectAsStateWithLifecycle()
    val addresses by model.addresses.all.collectAsStateWithLifecycle()
    val recordings by model.recordings.all.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<Recording?>(null) }
    val live = sessions.map { holder -> sessionRow(model, holder, holder === current) }
    val rest =
        addresses.filter { address -> sessions.none { it.session.target.id == address.address } }.map { address ->
            val contract = CONTRACTS.firstOrNull { it.id == address.contractId } ?: CONTRACTS.last()
            TargetRow(
                name = address.address,
                info = "UDP, ${shortName(contract)}",
                network = true,
                state = "Saved",
                good = null,
                current = false,
                open = { connectTo(model, context, asker, address.target(), contract) },
                forget = { model.addresses.remove(address) },
            )
        }
    TargetsScreen(
        rows = live + rest,
        recordings = recordings,
        actions =
            TargetsActions(
                discover = { model.navigator.open(Screen.Discover) },
                add = onAdd,
                examples = { model.navigator.open(Screen.Examples) },
                share = { context.startActivity(model.recordings.shareIntent(it)) },
                delete = { deleting = it },
            ),
    )
    deleting?.let { recording ->
        DeleteDialog(
            recording = recording,
            onDelete = {
                model.recordings.delete(recording)
                deleting = null
            },
            onClose = { deleting = null },
        )
    }
}

@Composable
private fun sessionRow(
    model: DebuggerModel,
    holder: SessionHolder,
    current: Boolean,
): TargetRow {
    val status by holder.session.status.collectAsStateWithLifecycle()
    val (state, good) =
        when (status) {
            is Status.Open -> "Connected" to true
            is Status.Connecting -> "Connecting" to null
            is Status.Failed, is Status.Refused -> "Failed" to false
            Status.Ended -> "Ended" to null
        }
    val target = holder.session.target
    return TargetRow(
        name = target.name,
        info = "${target.carrier.word}, ${shortName(holder.session.contract)}",
        network = target.carrier == Carrier.UDP,
        state = state,
        good = good,
        current = current,
        open = {
            model.choose(holder)
            model.navigator.open(Screen.Health)
        },
    )
}

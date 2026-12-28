package dev.tpp.debugger.app

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.model.ScanStop
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.screens.DiscoverActions
import dev.tpp.debugger.screens.DiscoverScreen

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
    val known by model.contracts.known.collectAsStateWithLifecycle()
    val boards by model.usb.boards.collectAsStateWithLifecycle(emptyList())
    LifecycleStartEffect(model) {
        model.finder.start(context.allows(BLUETOOTH_PERMISSIONS))
        onStopOrDispose { model.finder.stop() }
    }
    DiscoverScreen(
        found = found,
        addresses = addresses,
        contracts = known.all,
        boards = boards,
        actions =
            DiscoverActions(
                connect = { target, contract ->
                    // A choice for an address is kept, so that Targets opens it the same way.
                    addresses.firstOrNull { it.address == target.id }?.let { model.addresses.add(it.copy(contractId = contract.id)) }
                    connectTo(model, context, asker, target, contract)
                },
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
    val needed =
        when (target.carrier) {
            Carrier.UDP -> NETWORK_PERMISSIONS
            Carrier.BLUETOOTH -> BLUETOOTH_PERMISSIONS
            Carrier.USB -> emptyList() // Android asks for each board when it is opened
        }
    asker.ask(needed) { allowed ->
        if (allowed) {
            model.connect(target, contract)
            model.navigator.open(Screen.Health)
        } else {
            Toast.makeText(context, "Android does not let the app reach this target until you allow it.", Toast.LENGTH_LONG).show()
        }
    }
}

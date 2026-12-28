package dev.tpp.debugger.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.model.Address
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.model.OwnContract
import dev.tpp.debugger.model.Recording
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.model.SessionHolder
import dev.tpp.debugger.screens.ContractRow
import dev.tpp.debugger.screens.DeleteDialog
import dev.tpp.debugger.screens.TargetRow
import dev.tpp.debugger.screens.TargetsActions
import dev.tpp.debugger.screens.TargetsScreen
import dev.tpp.debugger.screens.shortName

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
    val known by model.contracts.known.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf<OwnContract?>(null) }
    var deleting by remember { mutableStateOf<Recording?>(null) }
    var forgetting by remember { mutableStateOf<Address?>(null) }
    val live = sessions.map { holder -> sessionRow(model, holder, holder === current) }
    val rest =
        addresses.filter { address -> sessions.none { it.session.target.id == address.address } }.map { address ->
            val contract = known.find(address.contractId)
            TargetRow(
                name = address.address,
                info = if (contract != null) "UDP, ${shortName(contract)}" else if (known.ready) "UDP, its contract is gone. Tap to choose one" else "UDP",
                network = true,
                state = "Saved",
                good = null,
                current = false,
                open = { if (contract != null) connectTo(model, context, asker, address.target(), contract) else model.navigator.open(Screen.Discover) },
                forget = { if (model.keys.of(address.target()) == null) model.addresses.remove(address) else forgetting = address },
            )
        }
    TargetsScreen(
        rows = live + rest,
        recordings = recordings,
        contracts = known.own.map { own -> ContractRow(own.contract, own.problem) { leaving = own } },
        actions =
            TargetsActions(
                discover = { model.navigator.open(Screen.Discover) },
                add = onAdd,
                addContract = {
                    model.draft.clear()
                    model.navigator.open(Screen.AddContract)
                },
                examples = { model.navigator.open(Screen.Examples) },
                share = { context.startActivity(model.recordings.shareIntent(it)) },
                delete = { deleting = it },
            ),
    )
    deleting?.let { recording ->
        DeleteDialog(
            title = "Delete this recording?",
            text = "${recording.name} is deleted from this phone. This cannot be undone.",
            onDelete = {
                model.recordings.delete(recording)
                deleting = null
            },
            onClose = { deleting = null },
        )
    }
    forgetting?.let { address ->
        DeleteDialog(
            title = "Forget this address and its key?",
            text = "The key for ${address.address} is deleted from this phone too. This cannot be undone.",
            onDelete = {
                model.keys.delete(address.target())
                model.addresses.remove(address)
                forgetting = null
            },
            onClose = { forgetting = null },
        )
    }
    leaving?.let { own -> DeleteContract(model, own) { leaving = null } }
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

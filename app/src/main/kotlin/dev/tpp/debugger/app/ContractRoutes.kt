package dev.tpp.debugger.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tpp.debugger.model.ContractPart
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.model.OwnContract
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.screens.AddContractActions
import dev.tpp.debugger.screens.AddContractScreen
import dev.tpp.debugger.screens.DeleteDialog

/** Adds a contract, with Android's file picker. The app sees only the files that the person picks there. */
@Composable
fun AddContractRoute(model: DebuggerModel) {
    val view by model.draft.view.collectAsStateWithLifecycle()
    val known by model.contracts.known.collectAsStateWithLifecycle()
    var asked by rememberSaveable { mutableStateOf(ContractPart.DESCRIPTORS) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { model.draft.choose(asked, it) } }
    AddContractScreen(
        view = view,
        replaces = view.contract?.let { known.find(it.id) } != null,
        actions =
            AddContractActions(
                back = model.navigator::back,
                choose = {
                    asked = it
                    // Android knows no type for these files, so the picker shows all of them.
                    picker.launch(arrayOf("*/*"))
                },
                keep = { model.draft.keep { model.navigator.open(Screen.Targets) } },
            ),
    )
}

/** Asks before [own] is deleted, and says who still uses it. */
@Composable
fun DeleteContract(
    model: DebuggerModel,
    own: OwnContract,
    onClose: () -> Unit,
) {
    val addresses by model.addresses.all.collectAsStateWithLifecycle()
    val users = addresses.count { it.contractId == own.contract?.id }
    val name = own.contract?.title ?: "The contract"
    val rest = if (users == 0) "" else " $users of your addresses use it. They stay, and ask for another contract."
    DeleteDialog(
        title = "Delete this contract?",
        text = "$name is deleted from this phone. This cannot be undone.$rest",
        onDelete = {
            model.deleteContract(own)
            onClose()
        },
        onClose = onClose,
    )
}

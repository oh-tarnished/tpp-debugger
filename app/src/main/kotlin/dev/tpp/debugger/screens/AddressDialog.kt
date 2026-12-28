package dev.tpp.debugger.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.model.Address
import dev.tpp.debugger.model.addressProblem
import dev.tpp.debugger.ui.NameChoices

/** Asks for the address of a device, the port of this phone and the contract. */
@Composable
fun AddressDialog(
    contracts: List<Contract>,
    onAdd: (Address) -> Unit,
    onClose: () -> Unit,
) {
    var address by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf("") }
    val contract = contracts.firstOrNull { it.id == chosen } ?: contracts.last()
    val problem = addressProblem(address, port)
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(
                onClick = { onAdd(Address(address.trim(), port.trim().toIntOrNull() ?: 0, contract.id)) },
                enabled = problem == null,
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
        title = { Text("Add address") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address and port of the device") },
                    placeholder = { Text("192.168.1.20:4000") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it },
                    label = { Text("Port of this phone") },
                    placeholder = { Text("Any") },
                    supportingText = { Text("Only when the device sends to a fixed port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                NameChoices(contracts.map(::shortName), contracts.indexOf(contract), { chosen = contracts[it].id })
                if (address.isNotBlank() && problem != null) Text(problem, color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

/** Asks before something is deleted for good. */
@Composable
fun DeleteDialog(
    title: String,
    text: String,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onDelete) { Text("Delete") } },
        dismissButton = { TextButton(onClose) { Text("Keep") } },
        title = { Text(title) },
        text = { Text(text) },
    )
}

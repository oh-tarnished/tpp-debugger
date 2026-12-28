package dev.tpp.debugger.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.contract.Field
import dev.tpp.debugger.engine.contract.FieldType
import dev.tpp.debugger.engine.contract.allowed
import dev.tpp.debugger.engine.contract.check
import dev.tpp.debugger.theme.Mono
import dev.tpp.debugger.ui.Choices
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.monoTitle

private const val FEW = 3

/** One field of a form, entered the way its type needs, with its rule under it. */
@Composable
fun FieldInput(
    field: Field,
    value: String,
    onChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (field.type == FieldType.SWITCH) {
            SwitchInput(field, value, onChange)
            return@Column
        }
        Text(field.name, style = monoTitle())
        if (field.meaning.isNotEmpty()) Note(field.meaning)
        when (field.type) {
            FieldType.CHOICE -> ChoiceInput(field, value, onChange)
            FieldType.UNSUPPORTED -> Note("The app cannot fill in this kind of field yet, so it is not sent.")
            else -> TypedInput(field, value, onChange)
        }
    }
}

@Composable
private fun TypedInput(
    field: Field,
    value: String,
    onChange: (String) -> Unit,
) {
    val problem = field.check(value)
    val rule = problem ?: field.allowed().ifEmpty { "Any value is allowed" }
    val number = field.type == FieldType.NUMBER || field.type == FieldType.DURATION
    val big = MaterialTheme.typography.headlineSmall.copy(fontFamily = Mono)
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).semantics { contentDescription = field.name },
        textStyle = if (number) big else MaterialTheme.typography.bodyLarge.copy(fontFamily = Mono),
        suffix = if (field.unit.isEmpty()) null else ({ Text(field.unit) }),
        supportingText = { Text(rule, style = MaterialTheme.typography.bodySmall) },
        isError = problem != null,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
        singleLine = true,
        shape = RoundedCornerShape(20.dp),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.primary),
    )
}

@Composable
private fun SwitchInput(
    field: Field,
    value: String,
    onChange: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(field.name, style = monoTitle())
            if (field.meaning.isNotEmpty()) Note(field.meaning)
        }
        Switch(value == "true", { onChange(it.toString()) }, Modifier.semantics { contentDescription = field.name })
    }
}

@Composable
private fun ChoiceInput(
    field: Field,
    value: String,
    onChange: (String) -> Unit,
) {
    if (field.choices.size <= FEW) {
        Choices(field.choices, field.choices.indexOf(value), { onChange(field.choices[it]) })
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (choice in field.choices) FilterChip(choice == value, { onChange(choice) }, { Text(choice) }, Modifier.heightIn(min = 48.dp))
    }
}

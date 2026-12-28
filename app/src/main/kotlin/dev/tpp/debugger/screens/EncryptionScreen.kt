package dev.tpp.debugger.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.FillableData
import androidx.compose.ui.autofill.createFromText
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.fillableData
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.session.LinkKey
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.BackRow
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.Heading
import dev.tpp.debugger.ui.IconTile
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Title
import dev.tpp.debugger.ui.block
import dev.tpp.debugger.ui.monoTitle

/** What the Encryption screen shows. It never holds a key, only its number. */
class EncryptionView(
    /** The name of the target. */
    val name: String,
    /** The number of the key that is kept for it, or null. */
    val keyId: Int?,
    /** Whether the session was started with another key, or without this one. */
    val changed: Boolean,
    /** Why the last key was not kept, or null. */
    val problem: String? = null,
)

/** What a person can do about the key of a target. */
class EncryptionActions(
    /** Goes back. */
    val back: () -> Unit = {},
    /** Keeps the key with this number; it may overwrite the bytes afterwards. */
    val keep: (Int, ByteArray) -> Unit = { _, _ -> },
    /** Lets the person choose a file that holds the key with this number. */
    val file: (Int) -> Unit = {},
    /** Asks whether to delete the key. */
    val delete: () -> Unit = {},
    /** Connects again, with what is kept now. */
    val again: () -> Unit = {},
)

/** The key that a phone and a device share. A key goes in, and never comes out again. */
@Composable
fun EncryptionScreen(
    view: EncryptionView,
    actions: EncryptionActions,
) {
    Page {
        block { BackRow(actions.back) { Text(view.name, style = monoTitle()) } }
        block { Title("Encryption") }
        block { Note("The phone and the device share a secret key. They use it to encrypt what they say, and to notice when somebody changed it.") }
        block { Note(NOT_REVIEWED) }
        item { KeptRow(view.keyId, actions.delete) }
        if (view.changed) {
            block {
                Note(
                    if (view.keyId == null) "The key was deleted. The next connection is not protected." else "The next connection uses this key.",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            block { BigButton("Connect again", actions.again, Modifier.fillMaxWidth()) }
        }
        block { Heading(if (view.keyId == null) "Add the key" else "Replace the key") }
        block("form") { KeyForm(view, actions) }
        view.problem?.let { problem ->
            block("problem") {
                Text(problem, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
            }
        }
        block { Note("The app keeps the key encrypted on this phone, and never shows it again.") }
    }
}

/** What a person must know about the protection of Link. */
const val NOT_REVIEWED: String = "Nobody independent has checked the design of this encryption yet. Do not rely on it for anything that must stay secret or safe."

@Composable
private fun KeptRow(
    keyId: Int?,
    onDelete: () -> Unit,
) = GroupRow(
    index = 0,
    count = 1,
    title = if (keyId == null) "No key" else "Key $keyId",
    info = if (keyId == null) "Links to this target are not protected" else "Kept on this phone",
    selected = keyId != null,
    least = 88.dp,
    leading = { IconTile(AppIcons.Lock, keyId != null) },
    trailing = if (keyId == null) null else ({ IconButton(onDelete) { Icon(AppIcons.Cross, "Delete this key") } }),
)

/** Puts [length] dots in place of the digits, also for password managers. */
private fun SemanticsPropertyReceiver.hide(length: Int) {
    val dots = AnnotatedString("•".repeat(length))
    inputText = dots
    editableText = dots
    FillableData.createFromText("")?.let { fillableData = it }
}

@Composable
private fun KeyForm(
    view: EncryptionView,
    actions: EncryptionActions,
) {
    var number by rememberSaveable { mutableStateOf("0") }
    // Not saveable: Android would write the digits into the saved state of the app.
    val digits = remember { TextFieldState() }
    DisposableEffect(digits) { onDispose { digits.clearText() } }
    val id = number.trim().toIntOrNull()?.takeIf { it in 0..LinkKey.LAST_ID }
    val count = digits.text.count { !it.isWhitespace() }
    val word = if (view.keyId == null) "Keep" else "Replace"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = number,
            onValueChange = { number = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Number of the key") },
            supportingText = { Text("0 to 255, the same on the device") },
            isError = id == null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        OutlinedSecureTextField(
            state = digits,
            // Without this, the app tells other programs on the phone the digits themselves.
            modifier = Modifier.fillMaxWidth().semantics { hide(digits.text.length) },
            label = { Text("Key") },
            supportingText = { Text("$count of ${2 * LinkKey.BYTES} digits, 0 to 9 and a to f") },
            isError = count > 2 * LinkKey.BYTES,
            textObfuscationMode = TextObfuscationMode.Hidden,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton(
                "$word key",
                {
                    val secret = LinkKey.fromHex(digits.text)
                    if (id != null && secret != null) actions.keep(id, secret)
                    digits.clearText()
                },
                Modifier.weight(1f),
                enabled = id != null && LinkKey.fromHex(digits.text) != null,
            )
            BigButton("From a file", { id?.let(actions.file) }, Modifier.weight(1f), enabled = id != null, quiet = true)
        }
    }
}

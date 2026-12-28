package dev.tpp.debugger.app

import android.view.View
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tpp.debugger.engine.session.LinkKey
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.model.SessionHolder
import dev.tpp.debugger.model.readPicked
import dev.tpp.debugger.screens.DeleteDialog
import dev.tpp.debugger.screens.EncryptionActions
import dev.tpp.debugger.screens.EncryptionScreen
import dev.tpp.debugger.screens.EncryptionView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** No key file is longer: 64 digits, with spaces and line ends. */
private const val LONGEST_FILE = 1024

/** The key of the target of [holder]. */
@Composable
fun EncryptionRoute(
    model: DebuggerModel,
    holder: SessionHolder,
) {
    val target = holder.session.target
    val kept by model.keys.kept.collectAsStateWithLifecycle()
    val now = kept[model.keys.nameOf(target)]
    val context = LocalContext.current
    val work = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    var number by rememberSaveable { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf(false) }

    fun keep(
        id: Int,
        read: () -> ByteArray?,
    ) {
        problem = null
        work.launch {
            problem =
                withContext(Dispatchers.IO) {
                    val secret = read()
                    val wrong =
                        when {
                            secret == null -> "This is no key. A key is 32 bytes, or 64 digits from 0 to 9 and a to f."
                            LinkKey.isBlank(secret) -> "This is no secret: all its bytes are the same."
                            !model.keys.keep(target, id, secret) -> "This phone could not keep the key. Nothing was changed."
                            else -> null
                        }
                    secret?.fill(0)
                    wrong
                }
        }
    }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                keep(number) {
                    val content = context.readPicked(uri, LONGEST_FILE)
                    content?.let(LinkKey::fromFile).also { content?.fill(0) }
                }
            }
        }
    HideFromPictures()
    EncryptionScreen(
        view = EncryptionView(target.name, now?.id, changed = now != holder.key, problem),
        actions =
            EncryptionActions(
                back = model.navigator::back,
                keep = { id, secret -> keep(id) { secret } },
                file = {
                    number = it
                    // Android knows no type for these files, so the picker shows all of them.
                    picker.launch(arrayOf("*/*"))
                },
                delete = { deleting = true },
                again = {
                    model.connectAgain(holder)
                    model.navigator.open(Screen.Health)
                },
            ),
    )
    if (deleting) {
        DeleteDialog(
            title = "Delete this key?",
            text = "The key for ${target.name} is deleted from this phone. This cannot be undone, and the app cannot show you the key before. Without it, the next connection is not protected.",
            onDelete = {
                model.keys.delete(target)
                deleting = false
            },
            onClose = { deleting = false },
        )
    }
}

/** Keeps the screen out of screenshots, screen sharing and the list of recent apps, and away from password managers. */
@Composable
private fun HideFromPictures() {
    val window = LocalActivity.current?.window
    val view = LocalView.current
    DisposableEffect(window, view) {
        val before = view.importantForAutofill
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            view.importantForAutofill = before
        }
    }
}

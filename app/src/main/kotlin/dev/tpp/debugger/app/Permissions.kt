package dev.tpp.debugger.app

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

/** Asks for permissions, one question at a time. */
class Asker(
    private val context: Context,
    private val launch: (Array<String>) -> Unit,
) {
    private var then: ((Boolean) -> Unit)? = null

    /** Calls [then] with true when [permissions] are there, after asking for them if they are not. */
    fun ask(
        permissions: List<String>,
        then: (Boolean) -> Unit,
    ) {
        if (context.allows(permissions)) {
            then(true)
        } else {
            this.then = then
            launch(permissions.toTypedArray())
        }
    }

    internal fun answered(all: Boolean) {
        then?.invoke(all)
        then = null
    }
}

/** An [Asker] for this screen. */
@Composable
fun rememberAsker(): Asker {
    val context = LocalContext.current
    val holder = remember { arrayOfNulls<Asker>(1) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
            holder[0]?.answered(answers.isNotEmpty() && answers.values.all { it })
        }
    return remember { Asker(context) { launcher.launch(it) }.also { holder[0] = it } }
}

package dev.tpp.debugger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.tpp.debugger.app.DebuggerApp
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.theme.DebuggerTheme

/** The one activity of the app. */
class MainActivity : ComponentActivity() {
    private val model: DebuggerModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { DebuggerTheme { DebuggerApp(model) } }
    }
}

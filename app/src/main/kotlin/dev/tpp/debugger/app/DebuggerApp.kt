package dev.tpp.debugger.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tpp.debugger.model.DebuggerModel
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.model.Tab
import dev.tpp.debugger.screens.AddressDialog
import dev.tpp.debugger.screens.ExamplesScreen
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Title
import dev.tpp.debugger.ui.block

/** The whole app: the navigation bar, and the screen that the person is on. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DebuggerApp(model: DebuggerModel) {
    val navigator = model.navigator
    val current by model.current.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    BackHandler(navigator.canGoBack) { navigator.back() }
    Scaffold(bottomBar = { MainBar(navigator.now.tab) { navigator.open(it.root) } }) { insets ->
        Box(Modifier.padding(insets)) {
            when (val screen = navigator.now) {
                Screen.Discover -> DiscoverRoute(model) { adding = true }
                Screen.Targets -> TargetsRoute(model) { adding = true }
                Screen.Examples -> ExamplesScreen(navigator::back) { navigator.open(Screen.Discover) }
                else -> {
                    val holder = current
                    if (holder == null) NothingYet { navigator.open(Screen.Discover) } else SessionRoute(model, holder, screen)
                }
            }
        }
    }
    if (adding) {
        AddressDialog(
            onAdd = {
                model.addresses.add(it)
                adding = false
            },
            onClose = { adding = false },
        )
    }
}

/** The navigation bar with the five places. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MainBar(
    tab: Tab,
    onOpen: (Tab) -> Unit,
) {
    ShortNavigationBar {
        for (one in Tab.entries) {
            ShortNavigationBarItem(
                selected = one == tab,
                onClick = { onOpen(one) },
                icon = { Icon(one.icon, null) },
                label = { Text(one.label) },
            )
        }
    }
}

/** What the screens of a session show while there is none. */
@Composable
fun NothingYet(onDiscover: () -> Unit) {
    Page {
        block { Title("Nothing to show yet") }
        block { Note("Connect to a device first. Then this screen shows what it does.") }
        block { BigButton("Discover", onDiscover, Modifier.fillMaxWidth()) }
    }
}

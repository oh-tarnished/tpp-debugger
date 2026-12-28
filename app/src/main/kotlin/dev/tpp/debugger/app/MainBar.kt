package dev.tpp.debugger.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.model.Screen
import dev.tpp.debugger.model.Tab

/** A screen under the floating navigation bar. The bar leaves when the person scrolls down and returns when they scroll up. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MainFrame(
    screen: Screen,
    tab: Tab,
    onOpen: (Tab) -> Unit,
    content: @Composable () -> Unit,
) {
    val behavior = FloatingToolbarDefaults.exitAlwaysScrollBehavior(FloatingToolbarExitDirection.Bottom)
    LaunchedEffect(screen) { behavior.state.offset = 0f }
    Scaffold { insets ->
        val way = LocalLayoutDirection.current
        Box(Modifier.fillMaxSize().padding(insets.calculateStartPadding(way), insets.calculateTopPadding(), insets.calculateEndPadding(way)).nestedScroll(behavior)) {
            content()
            MainBar(tab, onOpen, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 16.dp), behavior)
        }
    }
}

/** The navigation bar with the five places: the icon of each, and the name of the one where the person is. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MainBar(
    tab: Tab,
    onOpen: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    behavior: FloatingToolbarScrollBehavior? = null,
) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier.selectableGroup(),
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        scrollBehavior = behavior,
        expandedShadowElevation = 6.dp,
    ) {
        for (one in Tab.entries) {
            val chosen = one == tab
            Place(one, chosen, if (chosen) Modifier.weight(1f, fill = false) else Modifier) { onOpen(one) }
        }
    }
}

/** One place of the bar. Holding it shows its name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Place(
    tab: Tab,
    chosen: Boolean,
    modifier: Modifier,
    onOpen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(if (chosen) colors.onPrimaryContainer else colors.onPrimaryContainer.copy(alpha = 0f), label = "back")
    val front by animateColorAsState(if (chosen) colors.primaryContainer else colors.onPrimaryContainer, label = "front")
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(tab.label) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(back)
                .selectable(chosen, role = Role.Tab, onClick = onOpen)
                .heightIn(min = 48.dp)
                .widthIn(min = 48.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (chosen) tab.chosenIcon else tab.icon, if (chosen) null else tab.label, tint = front)
            AnimatedVisibility(chosen) {
                Text(
                    tab.label,
                    Modifier.padding(start = 8.dp, end = 4.dp),
                    color = front,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

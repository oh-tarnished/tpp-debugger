package dev.tpp.debugger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The gap between two blocks of a screen. */
val BlockGap: Dp = 16.dp

/** Room for the floating navigation bar, so that the last block scrolls clear of it: its height of 64, its margin of 16 and a gap of 16. */
private val BarSpace = 96.dp

/** One screen: a list of blocks that scrolls. It goes on under the navigation bar and the system's own bar. */
@Composable
fun Page(
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    val bottom = BarSpace + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 28.dp, 16.dp, bottom), content = content)
}

/** One block of a [Page], with the gap after it. */
fun LazyListScope.block(
    key: Any? = null,
    content: @Composable () -> Unit,
) {
    item(key) { Box(Modifier.padding(bottom = BlockGap).fillMaxWidth()) { content() } }
}

/** The big title of a screen. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Title(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.displayMediumEmphasized)
}

/** The title of a part of a screen. */
@Composable
fun Heading(text: String) {
    Text(text, Modifier.padding(top = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

/** Text that explains. */
@Composable
fun Note(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

/** The way back, with what the screen is about beside it. */
@Composable
fun BackRow(
    onBack: () -> Unit,
    text: String = "",
    content: @Composable RowScope.() -> Unit = {},
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            onClick = onBack,
            modifier = Modifier.size(48.dp).semantics { contentDescription = "Back" },
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(AppIcons.Back, null) }
        }
        if (text.isNotEmpty()) Note(text)
        content()
    }
}

package dev.tpp.debugger.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The yellow of the embedded pillar, as in the approved design. The tertiary pair is the green of what went well.
private val Light =
    lightColorScheme(
        primary = Color(0xFF6B5000),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFCC005),
        onPrimaryContainer = Color(0xFF2B1F00),
        secondary = Color(0xFF6B5000),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFE7A3),
        onSecondaryContainer = Color(0xFF3A2C00),
        tertiary = Color(0xFF00391B),
        onTertiary = Color(0xFFC4F0D2),
        tertiaryContainer = Color(0xFFC4F0D2),
        onTertiaryContainer = Color(0xFF00391B),
        background = Color(0xFFFCFCFA),
        onBackground = Color(0xFF1B1B18),
        surface = Color(0xFFFCFCFA),
        onSurface = Color(0xFF1B1B18),
        surfaceVariant = Color(0xFFE2E2DC),
        onSurfaceVariant = Color(0xFF4B4A44),
        surfaceContainerLowest = Color(0xFFFCFCFA),
        surfaceContainerLow = Color(0xFFF0F0EC),
        surfaceContainer = Color(0xFFF0F0EC),
        surfaceContainerHigh = Color(0xFFE2E2DC),
        surfaceContainerHighest = Color(0xFFE2E2DC),
        outline = Color(0xFF74736B),
        outlineVariant = Color(0xFFE2E2DC),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFDAD5),
        errorContainer = Color(0xFFFFDAD5),
        onErrorContainer = Color(0xFF73120B),
    )

private val Dark =
    darkColorScheme(
        primary = Color(0xFFFCCF4D),
        onPrimary = Color(0xFF3A2C00),
        primaryContainer = Color(0xFFFCC005),
        onPrimaryContainer = Color(0xFF2B1F00),
        secondary = Color(0xFFFCCF4D),
        onSecondary = Color(0xFF3A2C00),
        secondaryContainer = Color(0xFF5A4300),
        onSecondaryContainer = Color(0xFFFFE3A0),
        tertiary = Color(0xFFC4F0D2),
        onTertiary = Color(0xFF0B5130),
        tertiaryContainer = Color(0xFF0B5130),
        onTertiaryContainer = Color(0xFFC4F0D2),
        background = Color(0xFF121210),
        onBackground = Color(0xFFE9E8E1),
        surface = Color(0xFF121210),
        onSurface = Color(0xFFE9E8E1),
        surfaceVariant = Color(0xFF30302B),
        onSurfaceVariant = Color(0xFFC8C7BD),
        surfaceContainerLowest = Color(0xFF121210),
        surfaceContainerLow = Color(0xFF1F1F1C),
        surfaceContainer = Color(0xFF1F1F1C),
        surfaceContainerHigh = Color(0xFF30302B),
        surfaceContainerHighest = Color(0xFF30302B),
        outline = Color(0xFF93928A),
        outlineVariant = Color(0xFF30302B),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF8C1D18),
        errorContainer = Color(0xFF8C1D18),
        onErrorContainer = Color(0xFFFFDAD5),
    )

/** The look of the app: its colours, its type and the expressive motion of Material 3. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DebuggerTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialExpressiveTheme(
        colorScheme = if (dark) Dark else Light,
        motionScheme = MotionScheme.expressive(),
        typography = AppType,
        content = content,
    )
}

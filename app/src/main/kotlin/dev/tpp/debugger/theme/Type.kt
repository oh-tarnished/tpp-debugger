package dev.tpp.debugger.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val WEIGHTS = listOf(400, 500, 600, 650, 700, 750)

/** Roboto Flex when the phone has it, as a Pixel does, and the font of the phone otherwise. */
private val Flex = FontFamily(WEIGHTS.map { Font(DeviceFontFamilyName("roboto-flex"), FontWeight(it)) })

/** The font of names, bytes and numbers. */
val Mono: FontFamily = FontFamily.Monospace

private fun style(
    size: Int,
    line: Int,
    weight: Int,
) = TextStyle(fontFamily = Flex, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight))

/** The type of the design: 45/52 for the title of a screen, down to 12/16 for the labels of the navigation. */
val AppType: Typography =
    Typography(
        displayMedium = style(45, 52, 750),
        displaySmall = style(36, 44, 750),
        headlineLarge = style(34, 42, 750),
        headlineMedium = style(26, 32, 750),
        headlineSmall = style(24, 30, 750),
        titleLarge = style(18, 24, 700),
        titleMedium = style(17, 24, 700),
        titleSmall = style(16, 22, 600),
        bodyLarge = style(16, 23, 400),
        bodyMedium = style(15, 22, 400),
        bodySmall = style(14, 20, 400),
        labelLarge = style(15, 20, 600),
        labelMedium = style(13, 18, 650),
        labelSmall = style(12, 16, 500),
    )

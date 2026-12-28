package dev.tpp.debugger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private const val BOX = 24f
private const val STROKE = 2f

/** The line icons of the design, 24 by 24 with a stroke of 2. They take the colour of the content around them. */
object AppIcons {
    /** Health. */
    val Health: ImageVector by lazy { line("Health", "M3 12h4l3-8 4 16 3-8h4") }

    /** Traffic. */
    val Traffic: ImageVector by lazy { line("Traffic", "M4 6h10M4 12h16M4 18h7") }

    /** Calls. */
    val Calls: ImageVector by lazy { line("Calls", "M4 12h15M13 6l6 6-6 6") }

    /** Tools. */
    val Tools: ImageVector by lazy { line("Tools", "M14.5 6.5a4 4 0 0 1 5-3.8l-2.6 2.6.3 2 2 .3 2.6-2.6a4 4 0 0 1-5.3 4.9L8 18.4a2 2 0 0 1-2.8-2.8l8.5-8.5") }

    /** Board. */
    val Board: ImageVector by lazy { line("Board", "M7 7h10v10H7zM10 3v4M14 3v4M10 17v4M14 17v4M3 10h4M3 14h4M17 10h4M17 14h4") }

    /** Received. */
    val Received: ImageVector by lazy { line("Received", "M17 7L7 17M7 9v8h8") }

    /** Sent. */
    val Sent: ImageVector by lazy { line("Sent", "M7 17L17 7M9 7h8v8") }

    /** Cross. */
    val Cross: ImageVector by lazy { line("Cross", "M6 6l12 12M18 6L6 18") }

    /** Back. */
    val Back: ImageVector by lazy { line("Back", "M19 12H5M11 6l-6 6 6 6") }

    /** Search. */
    val Search: ImageVector by lazy { line("Search", "M10.5 4a6.5 6.5 0 1 1 0 13 6.5 6.5 0 0 1 0-13zM15.5 15.5L20 20") }

    /** Pause. */
    val Pause: ImageVector by lazy { line("Pause", "M9 5v14M15 5v14") }

    /** Play. */
    val Play: ImageVector by lazy { line("Play", "M8 5l11 7-11 7z") }

    /** Flag. */
    val Flag: ImageVector by lazy { line("Flag", "M6 21V4h11l-2 4 2 4H6") }

    /** Share. */
    val Share: ImageVector by lazy { line("Share", "M12 15V3M8 7l4-4 4 4M5 13v7h14v-7") }

    /** Bluetooth. */
    val Bluetooth: ImageVector by lazy { line("Bluetooth", "M7 7l10 10-5 4V3l5 4L7 17") }

    /** Usb. */
    val Usb: ImageVector by lazy { line("Usb", "M12 21V4M9 6l3-3 3 3M12 17l-5-3v-3M12 14l5-3V8M6 9h2M16 7h2") }

    /** Network. */
    val Network: ImageVector by lazy { line("Network", "M3 9a13 13 0 0 1 18 0M6 13a8.5 8.5 0 0 1 12 0M9.5 16.5a3.6 3.6 0 0 1 5 0M12 20h.01") }

    /** Address. */
    val Address: ImageVector by lazy { line("Address", "M4 5h16v5H4zM4 14h16v5H4zM8 7.5h.01M8 16.5h.01") }

    /** Check. */
    val Check: ImageVector by lazy { line("Check", "M5 12.5l4.5 4.5L19 7.5") }

    /** Plus. */
    val Plus: ImageVector by lazy { line("Plus", "M12 5v14M5 12h14") }

    /** Star. */
    val Star: ImageVector by lazy { line("Star", "M12 4l2.3 5 5.4.6-4 3.7 1.1 5.4L12 16l-4.8 2.7 1.1-5.4-4-3.7 5.4-.6z") }

    /** Firmware. */
    val Firmware: ImageVector by lazy { line("Firmware", "M13 3L5 14h6l-1 7 8-11h-6z") }

    /** Save. */
    val Save: ImageVector by lazy { line("Save", "M12 4v11M7.5 10.5L12 15l4.5-4.5M5 20h14") }

    /** Lock. */
    val Lock: ImageVector by lazy { line("Lock", "M6 11h12v9H6zM8.5 11V8a3.5 3.5 0 0 1 7 0v3M12 15v2") }

    /** Agent. */
    val Agent: ImageVector by lazy { line("Agent", "M12 3v3M6 8h12v9H6zM9.5 12h.01M14.5 12h.01M9 21h6") }

    private fun line(
        name: String,
        path: String,
    ): ImageVector =
        ImageVector
            .Builder(name, BOX.dp, BOX.dp, BOX, BOX)
            .addPath(
                pathData = PathParser().parsePathString(path).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).build()
}

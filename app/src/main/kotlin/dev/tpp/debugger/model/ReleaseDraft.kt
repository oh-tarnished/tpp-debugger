package dev.tpp.debugger.model

import android.content.Context
import android.net.Uri
import dev.tpp.debugger.engine.firmware.BadRelease
import dev.tpp.debugger.engine.firmware.FirmwareRelease
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The two files of a release. */
enum class ReleasePart(
    /** What it is called on the screen. */
    val title: String,
    /** How it is made. */
    val hint: String,
    /** The most bytes that the app reads. */
    val limit: Int,
) {
    /** What the board runs. */
    IMAGE("Image", "The .bin file that the board runs", FirmwareRelease.LARGEST_IMAGE),

    /** What the image is, and who says so. */
    MANIFEST("Signed manifest", "The file from updates_sign", FirmwareRelease.MANIFEST_BYTES),
}

/** The release that a person chose, as the screen shows it. */
data class ReleaseView(
    /** The names of the files that were chosen. */
    val names: Map<ReleasePart, String> = emptyMap(),
    /** Whether the app reads or checks now. */
    val busy: Boolean = false,
    /** What the files are, when they fit. */
    val release: FirmwareRelease? = null,
    /** What is wrong, in one sentence. */
    val problem: String? = null,
)

/** Reads the files of a release and checks that they fit. It keeps them in memory only. */
class ReleaseDraft(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val now = MutableStateFlow(ReleaseView())
    private var files = emptyMap<ReleasePart, ChosenFile>()
    private var work: Job? = null

    /** What the screen shows. */
    val view: StateFlow<ReleaseView> = now

    /** Reads the file at [uri] as [part], and checks both files when both are there. */
    fun choose(
        part: ReleasePart,
        uri: Uri,
    ) {
        val before = work
        now.update { ReleaseView(it.names - part, busy = true) }
        work =
            scope.launch(Dispatchers.IO) {
                // One after the other, so that two quick choices do not lose each other.
                before?.join()
                val file = context.readPicked(uri, part.limit)?.let { ChosenFile(context.nameOfPicked(uri), it) }
                files = if (file == null) files - part else files + (part to file)
                val checked = if (file == null) named().copy(problem = "Android could not open this file. Choose it again.") else check()
                ensureActive()
                now.value = checked
            }
    }

    private fun named() = ReleaseView(files.mapValues { it.value.name })

    private fun check(): ReleaseView {
        val (image, manifest) = ReleasePart.entries.map { files[it] ?: return named() }
        return try {
            named().copy(release = FirmwareRelease.read(image.bytes, manifest.bytes))
        } catch (bad: BadRelease) {
            named().copy(problem = bad.message)
        }
    }
}

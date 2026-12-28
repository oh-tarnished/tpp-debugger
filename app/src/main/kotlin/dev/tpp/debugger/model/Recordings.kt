package dev.tpp.debugger.model

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dev.tpp.debugger.engine.log.recordingOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss")

/** One saved recording: its [file], with a name and a size for a person. */
data class Recording(
    /** Where it is. */
    val file: File,
) {
    /** The name without the ending. */
    val name: String get() = file.nameWithoutExtension

    /** The size in words. */
    val size: String get() = if (file.length() < KILO) "${file.length()} bytes" else "${file.length() / KILO} kB"

    private companion object {
        const val KILO = 1024
    }
}

/** The recordings that a person saved, in the private folder of the app. */
class Recordings(
    private val context: Context,
) {
    private val folder = File(context.filesDir, "recordings")
    private val now = MutableStateFlow(read())

    /** The recordings, newest first. */
    val all: StateFlow<List<Recording>> = now

    /** Saves [text] as a recording of [target]. */
    fun save(
        target: String,
        text: String,
    ): Recording {
        folder.mkdirs()
        val safe = target.map { if (it.isLetterOrDigit() || it in "-.") it else '-' }.joinToString("")
        val file = File(folder, "${LocalDateTime.now().format(STAMP)} $safe.jsonl")
        file.writeText(text)
        now.value = read()
        return Recording(file)
    }

    /** Deletes [recording] for good. */
    fun delete(recording: Recording) {
        recording.file.delete()
        now.value = read()
    }

    /** What opens the share sheet for [recording]; the person chooses who gets it. */
    fun shareIntent(recording: Recording): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.recordings", recording.file)
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("application/json")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Share this recording")
    }

    private fun read(): List<Recording> = folder.listFiles().orEmpty().sortedDescending().map(::Recording)
}

/** Everything that happened, as text. */
fun SessionHolder.recording(): String =
    recordingOf(
        target = session.target.name,
        carrier = session.target.carrier.word,
        contract = session.contract.source,
        counts = session.tracker.counts.value,
        events = session.log.snapshot(),
        protected = session.keyId != null,
    )

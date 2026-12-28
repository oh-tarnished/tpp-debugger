package dev.tpp.debugger.model

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.tpp.debugger.engine.contract.tidy
import java.io.ByteArrayOutputStream
import java.io.IOException

private const val LONGEST_NAME = 60

/** The provider of a file may be any app, so everything that it says or does can be wrong. */
@Suppress("TooGenericExceptionCaught")
private fun <T : Any> trusting(read: () -> T?): T? =
    try {
        read()
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }

/** What is in the file at [uri] that a person picked: at most [limit] bytes and one more, or null when Android cannot open it. */
fun Context.readPicked(
    uri: Uri,
    limit: Int,
): ByteArray? =
    trusting {
        contentResolver.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (out.size() <= limit) {
                val count = stream.read(buffer)
                if (count < 0) break
                out.write(buffer, 0, minOf(count, limit + 1 - out.size()))
            }
            buffer.fill(0)
            out.toByteArray()
        }
    }

/** The name of the file at [uri], ready to show. */
fun Context.nameOfPicked(uri: Uri): String {
    val name =
        trusting {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { row ->
                if (row.moveToFirst() && !row.isNull(0)) row.getString(0) else null
            }
        }
    return tidy(name ?: "The chosen file", LONGEST_NAME)
}

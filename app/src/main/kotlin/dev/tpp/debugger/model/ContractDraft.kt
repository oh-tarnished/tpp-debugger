package dev.tpp.debugger.model

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.ContractProblem
import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.contract.tidy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.IOException

private const val LONGEST_NAME = 60

/** The two files of a contract. */
enum class ContractPart(
    /** What it is called on the screen. */
    val title: String,
    /** How it is made or found. */
    val hint: String,
    /** The most bytes that the app reads. */
    val limit: Int,
) {
    /** The descriptor set of protoc. */
    DESCRIPTORS("Descriptor set", "A .binpb file from protoc", ProtoContract.LARGEST_DESCRIPTORS),

    /** The numbers of protoc-gen-link. */
    NUMBERS("Numbers", "The .link.json file from protoc-gen-link", ProtoContract.LARGEST_NUMBERS),
}

/** A file that a person chose. */
class ChosenFile(
    /** Its name, ready to show. */
    val name: String,
    /** What is in it; one byte more than the limit when it is too large. */
    val bytes: ByteArray,
)

/** The contract that a person is adding, as the screen shows it. */
data class DraftView(
    /** The files that were chosen. */
    val files: Map<ContractPart, ChosenFile> = emptyMap(),
    /** Whether the app reads or checks now. */
    val busy: Boolean = false,
    /** What the files are, when they are good. */
    val contract: Contract? = null,
    /** What is wrong, in one sentence. */
    val problem: String? = null,
)

/** Reads, checks and keeps the files of a new contract. */
class ContractDraft(
    private val context: Context,
    private val scope: CoroutineScope,
    private val contracts: Contracts,
) {
    private val now = MutableStateFlow(DraftView())
    private var work: Job? = null

    /** What the screen shows. */
    val view: StateFlow<DraftView> = now

    /** Starts again with nothing chosen. */
    fun clear() {
        work?.cancel()
        now.value = DraftView()
    }

    /** Reads the file at [uri] as [part], and checks both files when both are there. */
    fun choose(
        part: ContractPart,
        uri: Uri,
    ) {
        work?.cancel()
        now.update { DraftView(it.files - part, busy = true) }
        work =
            scope.launch(Dispatchers.IO) {
                val file = readOrNull(part, uri)
                ensureActive()
                now.update { old ->
                    val files = if (file == null) old.files else old.files + (part to file)
                    DraftView(files, problem = if (file == null) "Android could not open this file. Choose it again." else null)
                }
                if (file != null) check(now.value.files)
            }
    }

    /** Keeps the contract, and calls [done] with it afterwards. */
    fun keep(done: (Contract) -> Unit) {
        val files = now.value.files
        val (descriptors, numbers) = ContractPart.entries.map { files[it] ?: return }
        now.update { it.copy(busy = true) }
        work =
            scope.launch {
                try {
                    val contract = contracts.add(descriptors.bytes, numbers.bytes)
                    launch(Dispatchers.Main) { done(contract) }
                } catch (problem: ContractProblem) {
                    now.update { it.copy(busy = false, contract = null, problem = problem.message) }
                }
            }
    }

    private fun check(files: Map<ContractPart, ChosenFile>) {
        val (descriptors, numbers) = ContractPart.entries.map { files[it] ?: return }
        now.update { it.copy(busy = true) }
        val checked =
            try {
                DraftView(files, contract = ProtoContract.read(descriptors.bytes, numbers.bytes, own = true))
            } catch (problem: ContractProblem) {
                DraftView(files, problem = problem.message)
            }
        now.update { if (it.files == files) checked else it }
    }

    /** The provider of the file may be any app, so everything that it says or does can be wrong. */
    @Suppress("TooGenericExceptionCaught")
    private fun readOrNull(
        part: ContractPart,
        uri: Uri,
    ): ChosenFile? =
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (out.size() <= part.limit) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, minOf(count, part.limit + 1 - out.size()))
                }
                ChosenFile(nameOf(uri), out.toByteArray())
            }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }

    private fun nameOf(uri: Uri): String {
        val name =
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { row ->
                if (row.moveToFirst() && !row.isNull(0)) row.getString(0) else null
            }
        return tidy(name ?: "The chosen file", LONGEST_NAME)
    }
}

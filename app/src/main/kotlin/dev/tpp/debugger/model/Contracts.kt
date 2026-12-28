package dev.tpp.debugger.model

import android.content.Context
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.ContractProblem
import dev.tpp.debugger.engine.contract.LIGHT_NAME
import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER_NAME
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

private const val DESCRIPTORS = "contract.binpb"
private const val NUMBERS = "contract.link.json"
private const val NEW = "new"
private const val NAME_BYTES = 12
private const val MOST = 32

/** The contracts that are built into the app. */
val BUILT_IN: List<Contract> by lazy { listOf(RAW_THERMOMETER, ProtoContract.starter(), ProtoContract.light(), ProtoContract.updates()) }

/** The built-in contract that fits a device with the advertised [name] best; the starter service for a name that says nothing. */
fun contractFor(name: String): Contract {
    val (raw, starter, light) = BUILT_IN
    return when (name) {
        RAW_THERMOMETER_NAME -> raw
        LIGHT_NAME -> light
        else -> starter
    }
}

/** A contract that a person added: what was read from its files, or why they cannot be read any more. */
class OwnContract(
    /** Where the two files are. */
    val folder: File,
    /** The contract, or null when the files are damaged. */
    val contract: Contract?,
    /** Why there is no contract. */
    val problem: String? = null,
)

/** What the app can speak now. */
class KnownContracts(
    /** What a person added. */
    val own: List<OwnContract> = emptyList(),
    /** Whether the added ones were read from the phone already. */
    val ready: Boolean = false,
) {
    /** Every contract that can be chosen, the built-in ones first. */
    val all: List<Contract> = BUILT_IN + own.mapNotNull { it.contract }

    /** The contract with this [id], or null. */
    fun find(id: String): Contract? = all.firstOrNull { it.id == id }
}

/** The contracts of the app. The added ones are in its private folder, and are checked again each time the app starts. */
class Contracts(
    context: Context,
    scope: CoroutineScope,
) {
    private val root = File(context.filesDir, "contracts")
    private val writing = Mutex()
    private val now = MutableStateFlow(KnownContracts())

    /** What the app can speak. */
    val known: StateFlow<KnownContracts> = now

    init {
        scope.launch(Dispatchers.IO) { writing.withLock { refresh() } }
    }

    /** Checks the two files and keeps them. A contract with the same services takes the place of the older one. */
    suspend fun add(
        descriptors: ByteArray,
        numbers: ByteArray,
    ): Contract =
        withContext(Dispatchers.IO) {
            val contract = ProtoContract.read(descriptors, numbers, own = true)
            writing.withLock {
                val folder = File(root, nameOf(contract))
                if (!folder.exists() && now.value.own.size >= MOST) throw ContractProblem("The app keeps at most $MOST contracts. Delete one first.")
                try {
                    keep(folder, descriptors, numbers)
                } catch (_: IOException) {
                    throw ContractProblem("The phone could not save the contract. Is its storage full?")
                }
                refresh()
            }
            contract
        }

    /** Deletes [own] for good. */
    suspend fun delete(own: OwnContract): Unit =
        withContext(Dispatchers.IO) {
            writing.withLock {
                own.folder.deleteRecursively()
                refresh()
            }
        }

    /** Writes into a new folder first, so that a full or dying phone never leaves half a contract. */
    private fun keep(
        folder: File,
        descriptors: ByteArray,
        numbers: ByteArray,
    ) {
        val fresh = File(root, NEW)
        fresh.deleteRecursively()
        if (!fresh.mkdirs()) throw IOException("no folder")
        File(fresh, DESCRIPTORS).writeBytes(descriptors)
        File(fresh, NUMBERS).writeBytes(numbers)
        folder.deleteRecursively()
        if (!fresh.renameTo(folder)) throw IOException("not renamed")
    }

    private fun refresh() {
        val folders = root.listFiles().orEmpty().filter { it.isDirectory && it.name != NEW }
        now.value = KnownContracts(folders.map(::read).sortedBy { it.contract?.id.orEmpty() }, ready = true)
    }

    private fun read(folder: File): OwnContract =
        try {
            OwnContract(folder, ProtoContract.read(File(folder, DESCRIPTORS).readBytes(), File(folder, NUMBERS).readBytes(), own = true))
        } catch (broken: ContractProblem) {
            OwnContract(folder, null, broken.message)
        } catch (_: IOException) {
            OwnContract(folder, null, "Its files cannot be read.")
        }

    private fun nameOf(contract: Contract): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(contract.id.encodeToByteArray())
            .take(NAME_BYTES)
            .joinToString("") { "%02x".format(it) }
}

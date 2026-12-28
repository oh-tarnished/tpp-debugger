package dev.tpp.debugger.model

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import dev.tpp.debugger.bluetooth.BluetoothConnector
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.serial.SerialConnector
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.ConnectProblem
import dev.tpp.debugger.engine.session.Connector
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.ProblemKind
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.engine.session.UdpConnector
import dev.tpp.debugger.usb.UsbBoards
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A device needs a moment after a Bluetooth disconnect before it can be found again. */
private const val BETWEEN_CONNECTS_MS = 2000L

/** Connects to nothing, because the kept key cannot be opened. */
private val NoKey =
    Connector { _, _, _, _ ->
        throw ConnectProblem("This phone cannot open the key that it kept for this target. Give the key again", ProblemKind.KEY)
    }

/** What the app holds for as long as it runs: the sessions, the addresses, the contracts and the recordings. */
class DebuggerModel(
    application: Application,
) : AndroidViewModel(application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val bluetooth = BluetoothConnector(application)
    private val cable = SerialConnector { usb.open(it) }
    private val sessionsNow = MutableStateFlow<List<SessionHolder>>(emptyList())
    private val currentNow = MutableStateFlow<SessionHolder?>(null)

    /** Where the person is. */
    val navigator: Navigator = Navigator()

    /** Looks for Bluetooth devices. */
    val finder: Finder = Finder(application, scope)

    /** The boards on the USB cable. */
    val usb: UsbBoards = UsbBoards(application)

    /** The added addresses. */
    val addresses: Addresses = Addresses(application)

    /** The contracts that can be chosen. */
    val contracts: Contracts = Contracts(application, scope)

    /** The contract that the person is adding. */
    val draft: ContractDraft = ContractDraft(application, scope, contracts)

    /** The firmware that the person wants to send; it stays when the connection changes. */
    val release: ReleaseDraft = ReleaseDraft(application, scope)

    /** The keys that protect the links. */
    val keys: LinkKeys = LinkKeys(application, AndroidVault())

    /** The saved recordings. */
    val recordings: Recordings = Recordings(application)

    /** Every session, also those that ended. */
    val sessions: StateFlow<List<SessionHolder>> = sessionsNow

    /** The session that the screens show, or null when there is none. */
    val current: StateFlow<SessionHolder?> = currentNow

    /**
     * Starts to debug [target] as something that speaks [contract]; an earlier session with it ends. When a key is kept for
     * the target, the link is protected or does not open: the app never goes on without.
     */
    fun connect(
        target: Target,
        contract: Contract,
    ) {
        finder.stop()
        val kept = keys.of(target)
        val key = if (kept == null) null else keys.open(target)
        val connector = if (kept != null && key == null) NoKey else connectorOf(target.carrier)
        val session = DebugSession(target, contract, connector, scope, SystemClock::elapsedRealtime, key = key)
        val holder = SessionHolder(session, scope, kept)
        val old = sessionsNow.value.filter { it.session.target.id == target.id }
        sessionsNow.update { it - old.toSet() + holder }
        currentNow.value = holder
        scope.launch {
            old.forEach { it.close() }
            if (old.isNotEmpty() && target.carrier == Carrier.BLUETOOTH) delay(BETWEEN_CONNECTS_MS)
            session.start()
        }
    }

    private fun connectorOf(carrier: Carrier): Connector =
        when (carrier) {
            Carrier.BLUETOOTH -> bluetooth
            Carrier.UDP -> UdpConnector
            Carrier.USB -> cable
        }

    /** Connects again to the target of [holder]. */
    fun connectAgain(holder: SessionHolder): Unit = connect(holder.session.target, holder.session.contract)

    /** Shows [holder] on the screens. */
    fun choose(holder: SessionHolder) {
        currentNow.value = holder
    }

    /** Says goodbye to the device of [holder]. */
    fun disconnect(holder: SessionHolder) {
        scope.launch { holder.close() }
    }

    /** Deletes the contract [own] for good; sessions that use it go on until they end. */
    fun deleteContract(own: OwnContract) {
        scope.launch { contracts.delete(own) }
    }

    override fun onCleared() {
        finder.stop()
        scope.launch {
            sessionsNow.value.forEach { it.close() }
            scope.cancel()
        }
    }
}

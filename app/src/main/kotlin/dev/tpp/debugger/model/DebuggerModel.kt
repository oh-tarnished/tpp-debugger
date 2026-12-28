package dev.tpp.debugger.model

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import dev.tpp.debugger.bluetooth.BluetoothConnector
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.LIGHT_NAME
import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER_NAME
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.engine.session.UdpConnector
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

/** The contracts that the app knows. */
val CONTRACTS: List<Contract> by lazy { listOf(RAW_THERMOMETER, ProtoContract.starter(), ProtoContract.light()) }

/** The contract that fits a device with the advertised [name] best; the starter service for a name that says nothing. */
fun contractFor(name: String): Contract {
    val (raw, starter, light) = CONTRACTS
    return when (name) {
        RAW_THERMOMETER_NAME -> raw
        LIGHT_NAME -> light
        else -> starter
    }
}

/** What the app holds for as long as it runs: the sessions, the addresses and the recordings. */
class DebuggerModel(
    application: Application,
) : AndroidViewModel(application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val bluetooth = BluetoothConnector(application)
    private val sessionsNow = MutableStateFlow<List<SessionHolder>>(emptyList())
    private val currentNow = MutableStateFlow<SessionHolder?>(null)

    /** Where the person is. */
    val navigator: Navigator = Navigator()

    /** Looks for Bluetooth devices. */
    val finder: Finder = Finder(application, scope)

    /** The added addresses. */
    val addresses: Addresses = Addresses(application)

    /** The saved recordings. */
    val recordings: Recordings = Recordings(application)

    /** Every session, also those that ended. */
    val sessions: StateFlow<List<SessionHolder>> = sessionsNow

    /** The session that the screens show, or null when there is none. */
    val current: StateFlow<SessionHolder?> = currentNow

    /** Starts to debug [target] as something that speaks [contract]; an earlier session with it ends. */
    fun connect(
        target: Target,
        contract: Contract,
    ) {
        finder.stop()
        val connector = if (target.carrier == Carrier.BLUETOOTH) bluetooth else UdpConnector
        val session = DebugSession(target, contract, connector, scope, SystemClock::elapsedRealtime)
        val holder = SessionHolder(session, scope)
        val old = sessionsNow.value.filter { it.session.target.id == target.id }
        sessionsNow.update { it - old.toSet() + holder }
        currentNow.value = holder
        scope.launch {
            old.forEach { it.close() }
            if (old.isNotEmpty() && target.carrier == Carrier.BLUETOOTH) delay(BETWEEN_CONNECTS_MS)
            session.start()
        }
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

    override fun onCleared() {
        finder.stop()
        scope.launch {
            sessionsNow.value.forEach { it.close() }
            scope.cancel()
        }
    }
}

package dev.tpp.debugger.model

import android.content.Context
import android.os.Build
import dev.tpp.android.bluetooth.platform.GattScanException
import dev.tpp.debugger.bluetooth.BluetoothScan
import dev.tpp.debugger.bluetooth.Heard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Whether this phone can use the Bluetooth driver of Link, which needs Android 13. */
val BLUETOOTH_SUPPORTED: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Why the app does not look for devices. */
enum class ScanStop {
    /** It has not started, or it was stopped. */
    IDLE,

    /** The app may not use Bluetooth. */
    PERMISSION,

    /** Bluetooth is off. */
    OFF,

    /** This Android is too old. */
    TOO_OLD,

    /** The phone refused to scan. */
    REFUSED,
}

/** What the search has found. [stop] is null while it runs. */
data class Found(
    val stop: ScanStop? = ScanStop.IDLE,
    val heard: List<Heard> = emptyList(),
)

/** Looks for Bluetooth devices while the Discover screen is open. */
class Finder(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val scan = BluetoothScan(context)
    private val foundNow = MutableStateFlow(Found())
    private var job: Job? = null

    /** What was found. */
    val found: StateFlow<Found> = foundNow

    /** Whether Bluetooth is on now. */
    val isOn: Boolean get() = scan.isOn

    /** Starts to look, or starts again. [allowed] is whether the permission is there. */
    fun start(allowed: Boolean) {
        stop()
        val stopped =
            when {
                !BLUETOOTH_SUPPORTED -> ScanStop.TOO_OLD
                !allowed -> ScanStop.PERMISSION
                !scan.isOn -> ScanStop.OFF
                else -> null
            }
        foundNow.update { it.copy(stop = stopped) }
        if (stopped != null) return
        job =
            scope.launch {
                try {
                    scan.heard().collect(::add)
                } catch (denied: SecurityException) {
                    foundNow.update { it.copy(stop = ScanStop.PERMISSION) }
                } catch (off: IllegalStateException) {
                    foundNow.update { it.copy(stop = ScanStop.OFF) }
                } catch (refused: GattScanException) {
                    foundNow.update { it.copy(stop = ScanStop.REFUSED) }
                }
            }
    }

    private fun add(heard: Heard) {
        foundNow.update { found ->
            val at = found.heard.indexOfFirst { it.target.id == heard.target.id }
            found.copy(heard = if (at < 0) found.heard + heard else found.heard.toMutableList().also { it[at] = heard })
        }
    }

    /** Stops looking; what was found stays. */
    fun stop() {
        job?.cancel()
        job = null
        foundNow.update { it.copy(stop = it.stop ?: ScanStop.IDLE) }
    }
}

package dev.tpp.debugger.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import dev.tpp.android.bluetooth.link.LinkProfile
import dev.tpp.android.bluetooth.platform.GattScanException
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER_NAME
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.Target
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID

/** A device that a scan heard: [strength] is in dBm. */
class Heard(
    val target: Target,
    val strength: Int,
)

/** Finds devices that say they speak Link, or that have the name of the thermometer example. */
class BluetoothScan(
    context: Context,
) {
    private val context: Context = context.applicationContext

    /** Whether Bluetooth is on now. */
    val isOn: Boolean get() = adapter()?.isEnabled == true

    private fun adapter() = context.getSystemService(BluetoothManager::class.java)?.adapter

    /**
     * What is heard, again with every advertisement. The scan runs while this is collected. It fails with a
     * SecurityException without the permission, an IllegalStateException when Bluetooth is off, and a
     * [GattScanException] when the phone refuses.
     */
    @SuppressLint("MissingPermission") // the exception of the missing permission is handed to the collector
    fun heard(): Flow<Heard> =
        callbackFlow {
            val scanner = adapter()?.bluetoothLeScanner
            val callback =
                object : ScanCallback() {
                    override fun onScanResult(
                        callbackType: Int,
                        result: ScanResult,
                    ) {
                        val address = result.device.address
                        val target = Target(address, result.scanRecord?.deviceName ?: address, Carrier.BLUETOOTH, result.device)
                        trySend(Heard(target, result.rssi))
                    }

                    override fun onScanFailed(errorCode: Int) {
                        close(GattScanException(errorCode))
                    }
                }
            val byService = ScanFilter.Builder().setServiceUuid(ParcelUuid(UUID.fromString(LinkProfile.SERVICE)))
            val byName = ScanFilter.Builder().setDeviceName(RAW_THERMOMETER_NAME)
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            try {
                val ready = checkNotNull(scanner) { "Bluetooth is off" }
                ready.startScan(listOf(byService.build(), byName.build()), settings, callback)
            } catch (denied: SecurityException) {
                close(denied)
            } catch (off: IllegalStateException) {
                close(off)
            }
            awaitClose { stop(scanner, callback) }
        }.buffer(BUFFER)

    @SuppressLint("MissingPermission")
    private fun stop(
        scanner: BluetoothLeScanner?,
        callback: ScanCallback,
    ) {
        try {
            scanner?.stopScan(callback)
        } catch (denied: SecurityException) {
            // the permission was taken away: Android ended the scan itself
        } catch (off: IllegalStateException) {
            // Bluetooth was switched off: the scan is gone
        }
    }

    private companion object {
        const val BUFFER = 64
    }
}

package dev.tpp.android.bluetooth.platform

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID

/** The scan failed to start or stopped: [code] is the SCAN_FAILED_* value of Android's ScanCallback. */
public class GattScanException(
    /** The SCAN_FAILED_* code of Android. */
    public val code: Int,
) : Exception("the BLE scan failed with code $code")

/**
 * A small scanner for the peripherals that advertise a service, by service UUID. Android's filter also matches the scan
 * response, so the service may be in either.
 */
public object GattScanner {
    /** The scan settings of the default: low latency. */
    public fun lowLatency(): ScanSettings {
        val builder = ScanSettings.Builder()
        return builder.setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
    }

    /**
     * The peripherals that advertise [serviceUuid], each device once per collection, as they are found. The scan starts
     * when the flow is collected and stops when the collector ends. The flow fails with a [SecurityException] when
     * BLUETOOTH_SCAN is missing, with an [IllegalStateException] when Bluetooth is off or absent, and with a
     * [GattScanException] when the stack reports a failure. The application asks for the permission first.
     */
    public fun scan(
        context: Context,
        serviceUuid: String,
        settings: ScanSettings = lowLatency(),
    ): Flow<BluetoothDevice> =
        callbackFlow {
            val service = ParcelUuid(UUID.fromString(serviceUuid))
            val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
            val seen = HashSet<String>()
            val callback =
                object : ScanCallback() {
                    override fun onScanResult(
                        callbackType: Int,
                        result: ScanResult,
                    ) {
                        if (seen.add(result.device.address)) trySend(result.device)
                    }

                    override fun onScanFailed(errorCode: Int) {
                        close(GattScanException(errorCode))
                    }
                }
            val filters = listOf(ScanFilter.Builder().setServiceUuid(service).build())
            try {
                checkNotNull(scanner) { "Bluetooth is off or missing" }.startScan(filters, settings, callback)
            } catch (e: SecurityException) {
                close(e)
            } catch (e: IllegalStateException) {
                close(e)
            }
            awaitClose { stop(scanner, callback) }
        }.buffer(Channel.UNLIMITED)

    private fun stop(
        scanner: BluetoothLeScanner?,
        callback: ScanCallback,
    ) {
        try {
            scanner?.stopScan(callback)
        } catch (ignored: SecurityException) {
            // the permission was revoked: Android stops the scan of an application that lost it
        } catch (ignored: IllegalStateException) {
            // Bluetooth was switched off: the scan is gone already
        }
    }
}

package dev.tpp.android.bluetooth.platform

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattConnectionSettings
import android.content.Context
import android.os.Build
import java.util.concurrent.Executor

/**
 * Opens the GATT connection. In the SDK of API 37 every form of `BluetoothDevice.connectGatt` that takes a Context is
 * deprecated in favour of one that takes [BluetoothGattConnectionSettings] and an Executor, which exists only from API
 * 37. So the new form is used where it exists and the old one below (Q203); the old one is the single deprecated call
 * of the module, and it is the call that every Android application of API 33 to 36 has to make.
 */
internal object Connector {
    /** The first API level with the form of connectGatt that takes the settings and an Executor. */
    const val SETTINGS_API: Int = 37

    /** The callbacks run on the binder thread of the stack, as they come: the executor runs the task at once. */
    private val direct: Executor = Executor(Runnable::run)

    /**
     * Starts a connection to [device] over LE (transport LE, no autoConnect, and no automatic MTU exchange where the
     * setting exists: the client has its own MTU step) and gives the connection, or null when the stack refuses
     * it or BLUETOOTH_CONNECT is missing.
     */
    fun open(
        context: Context,
        device: BluetoothDevice,
        callback: BluetoothGattCallback,
    ): BluetoothGatt? =
        if (Build.VERSION.SDK_INT >= SETTINGS_API) {
            try {
                val settings =
                    BluetoothGattConnectionSettings
                        .Builder()
                        .setTransport(BluetoothDevice.TRANSPORT_LE)
                        .setAutoConnectEnabled(false)
                        .setAutomaticMtuEnabled(false)
                        .build()
                device.connectGatt(settings, direct, callback)
            } catch (ignored: SecurityException) {
                null // the permission was revoked: the stack refuses the connection
            }
        } else {
            connectLegacy(context, device, callback)
        }

    // The deprecation is the SDK's own: its replacement does not exist before API 37 (Q203).
    @Suppress("DEPRECATION")
    private fun connectLegacy(
        context: Context,
        device: BluetoothDevice,
        callback: BluetoothGattCallback,
    ): BluetoothGatt? =
        try {
            device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (ignored: SecurityException) {
            null // the permission was revoked: the stack refuses the connection
        }
}

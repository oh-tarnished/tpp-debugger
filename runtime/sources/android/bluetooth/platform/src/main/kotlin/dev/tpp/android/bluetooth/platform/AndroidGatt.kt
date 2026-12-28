package dev.tpp.android.bluetooth.platform

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.content.Context
import dev.tpp.android.bluetooth.gatt.Gatt
import dev.tpp.android.bluetooth.gatt.GattBond
import dev.tpp.android.bluetooth.gatt.GattCallback
import dev.tpp.android.bluetooth.gatt.GattIds
import dev.tpp.android.bluetooth.gatt.GattProfile
import dev.tpp.android.bluetooth.gatt.GattShape
import dev.tpp.android.bluetooth.gatt.WriteResult
import java.util.UUID

private val CCCD: UUID = UUID.fromString(GattIds.CCCD)

/**
 * The [Gatt] of the client over Android's BluetoothGatt, for one [device]. Every [connect] makes a new
 * BluetoothGatt (`connectGatt` over LE, autoConnect false: see [Connector]) and a new callback object; [release] is
 * `disconnect()` and `close()` of that connection, and its late callbacks are dropped.
 *
 * Every call that needs BLUETOOTH_CONNECT is made inside a try block for SecurityException: the permission is checked
 * by the client before each attempt (see [AndroidPermissions]), but the user can revoke it while connected, and
 * Android then throws. That is a refused request, not a crash. The API 33 forms are used (the write calls take their
 * value and give an Int); that is why the module's minSdk is 33 (Q200). The one deprecated call is in [Connector]
 * (Q203).
 *
 * @param context any context of the application
 * @param device the peripheral to connect to
 * @param profile the service and the two characteristics that the client works with
 */
public class AndroidGatt(
    context: Context,
    private val device: BluetoothDevice,
    profile: GattProfile,
) : Gatt {
    private val context: Context = context.applicationContext
    private val service: UUID = UUID.fromString(profile.service)
    private val toDevice: UUID = UUID.fromString(profile.toDevice)
    private val fromDevice: UUID = UUID.fromString(profile.fromDevice)

    @Volatile
    private var current: Connection? = null

    override val bluetoothOn: Boolean
        get() = context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

    override val bond: GattBond
        get() =
            try {
                Mapping.bond(device.bondState)
            } catch (ignored: SecurityException) {
                GattBond.NONE // the permission was revoked: the connect will fail by itself
            }

    override fun connect(callback: GattCallback): Boolean {
        release()
        val connection = Connection(callback, fromDevice)
        val gatt = Connector.open(context, device, connection)
        connection.gatt = gatt
        if (gatt != null) current = connection
        return gatt != null
    }

    override fun discoverServices(): Boolean =
        try {
            current?.gatt?.discoverServices() == true
        } catch (ignored: SecurityException) {
            false
        }

    override fun requestMtu(attMtu: Int): Boolean =
        try {
            current?.gatt?.requestMtu(attMtu) == true
        } catch (ignored: SecurityException) {
            false
        }

    override fun shape(): GattShape {
        val found = current?.gatt?.getService(service)
        return Mapping.shape(
            found != null,
            found?.getCharacteristic(toDevice)?.properties,
            found?.getCharacteristic(fromDevice)?.properties,
        )
    }

    override fun enableNotifications(): Boolean {
        val connection = current
        val gatt = connection?.gatt
        val from = gatt?.getService(service)?.getCharacteristic(fromDevice)
        val cccd = from?.getDescriptor(CCCD)
        return if (gatt == null || from == null || cccd == null) {
            false
        } else {
            connection.cccdWritten = Mapping.enableValue()
            try {
                gatt.setCharacteristicNotification(from, true) &&
                    Mapping.accepted(gatt.writeDescriptor(cccd, connection.cccdWritten))
            } catch (ignored: SecurityException) {
                false
            }
        }
    }

    override fun writeWithoutResponse(unit: ByteArray): WriteResult {
        val gatt = current?.gatt
        val to = gatt?.getService(service)?.getCharacteristic(toDevice)
        return if (gatt == null || to == null) {
            WriteResult.FAILED
        } else {
            try {
                Mapping.writeResult(
                    gatt.writeCharacteristic(to, unit, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE),
                )
            } catch (ignored: SecurityException) {
                WriteResult.FAILED
            }
        }
    }

    override fun release() {
        val connection = current ?: return
        current = null
        connection.released = true
        connection.gatt?.let { closeOf(it) }
    }

    private fun closeOf(gatt: BluetoothGatt) {
        try {
            gatt.disconnect()
        } catch (ignored: SecurityException) {
            // without the permission the link cannot be asked to end; close() below still frees the client
        }
        try {
            gatt.close()
        } catch (ignored: SecurityException) {
            // nothing more can be done: Android frees the client when the process ends
        }
    }
}

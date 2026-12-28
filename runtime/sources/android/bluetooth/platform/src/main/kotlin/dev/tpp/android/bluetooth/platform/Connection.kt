package dev.tpp.android.bluetooth.platform

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import dev.tpp.android.bluetooth.gatt.GattCallback
import java.util.UUID

/**
 * One connection of [AndroidGatt]: the Android callback object of one `connectGatt`, and the state that belongs to
 * that connection. It forwards the events as they come, on the binder thread of the stack (the client only posts
 * them to its owner), and says nothing once it is [released]: a late callback of a connection that was closed must
 * not reach the client. Only the notifications of [fromDevice] are passed on.
 */
internal class Connection(
    private val target: GattCallback,
    private val fromDevice: UUID,
) : BluetoothGattCallback() {
    /** Set by release(): from then on nothing is forwarded. */
    @Volatile
    var released: Boolean = false

    /** The Android connection; null until connectGatt returned (or when it refused). */
    @Volatile
    var gatt: BluetoothGatt? = null

    /** The CCCD value of the write in flight: the callback does not carry it, so what was written is kept here. */
    @Volatile
    var cccdWritten: ByteArray = ByteArray(0)

    override fun onConnectionStateChange(
        gatt: BluetoothGatt,
        status: Int,
        newState: Int,
    ) {
        val connected = Mapping.connected(newState)
        if (!released && connected != null) target.onConnectionState(connected, status)
    }

    override fun onServicesDiscovered(
        gatt: BluetoothGatt,
        status: Int,
    ) {
        if (!released) target.onServicesDiscovered(status)
    }

    override fun onMtuChanged(
        gatt: BluetoothGatt,
        mtu: Int,
        status: Int,
    ) {
        if (!released) target.onMtuChanged(mtu, status)
    }

    override fun onDescriptorWrite(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
        status: Int,
    ) {
        if (!released) target.onDescriptorWritten(Mapping.notificationsOn(cccdWritten), status)
    }

    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
    ) {
        if (!released && characteristic.uuid == fromDevice) target.onCharacteristicChanged(value)
    }

    override fun onCharacteristicWrite(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        status: Int,
    ) {
        if (!released) target.onWriteCompleted(status)
    }

    override fun onServiceChanged(gatt: BluetoothGatt) {
        if (!released) target.onServiceChanged()
    }
}

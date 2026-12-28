package dev.tpp.android.bluetooth.platform

import dev.tpp.android.bluetooth.gatt.GattBond
import dev.tpp.android.bluetooth.gatt.GattShape
import dev.tpp.android.bluetooth.gatt.WriteResult

/**
 * The numbers of the Android stack that the binding reads, copied here so that the functions below run on the JVM
 * with no Android class. The values are the ones of android.jar (BluetoothStatusCodes, BluetoothProfile,
 * BluetoothGatt); a test compiled against android.jar compares each of them with the constant of the SDK.
 */
internal object AndroidCodes {
    /** BluetoothStatusCodes.SUCCESS: a request of API 33 was accepted (also BluetoothGatt.GATT_SUCCESS). */
    const val SUCCESS: Int = 0

    /** BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY: another write or request is in progress. */
    const val GATT_WRITE_REQUEST_BUSY: Int = 201

    /** BluetoothProfile.STATE_DISCONNECTED. */
    const val STATE_DISCONNECTED: Int = 0

    /** BluetoothProfile.STATE_CONNECTED. */
    const val STATE_CONNECTED: Int = 2

    /** BluetoothDevice.BOND_NONE. */
    const val BOND_NONE: Int = 10

    /** BluetoothDevice.BOND_BONDING. */
    const val BOND_BONDING: Int = 11

    /** BluetoothDevice.BOND_BONDED. */
    const val BOND_BONDED: Int = 12
}

/** The pure translations between what Android says and what the GATT client asks for. */
internal object Mapping {
    /** Notifications on, as written to the CCCD (BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE). */
    private val enableNotification: ByteArray = byteArrayOf(0x01, 0x00)

    /** A copy of the CCCD value that switches the notifications on. */
    fun enableValue(): ByteArray = enableNotification.copyOf()

    /**
     * The result of `writeCharacteristic` (API 33, an Int): success is [WriteResult.ACCEPTED], busy is
     * [WriteResult.REFUSED_NOW] (nothing was queued: the same bytes are offered again), anything else is
     * [WriteResult.FAILED] (not connected, no permission, not supported, unknown).
     */
    fun writeResult(code: Int): WriteResult =
        when (code) {
            AndroidCodes.SUCCESS -> WriteResult.ACCEPTED
            AndroidCodes.GATT_WRITE_REQUEST_BUSY -> WriteResult.REFUSED_NOW
            else -> WriteResult.FAILED
        }

    /** The Int that `writeDescriptor` (API 33) gives: only success is an accepted request. */
    fun accepted(code: Int): Boolean = code == AndroidCodes.SUCCESS

    /**
     * The new state of `onConnectionStateChange` as the Boolean of the client: true is connected, false is
     * disconnected, and null is a transitional state (connecting, disconnecting) that says nothing yet.
     */
    fun connected(newState: Int): Boolean? =
        when (newState) {
            AndroidCodes.STATE_CONNECTED -> true
            AndroidCodes.STATE_DISCONNECTED -> false
            else -> null
        }

    /** The bond of `BluetoothDevice.getBondState()`: BONDED and BONDING as they are, anything else is NONE. */
    fun bond(state: Int): GattBond =
        when (state) {
            AndroidCodes.BOND_BONDED -> GattBond.BONDED
            AndroidCodes.BOND_BONDING -> GattBond.BONDING
            else -> GattBond.NONE
        }

    /** True when the CCCD value [value] switches the notifications on (bit 0 of the first byte). */
    fun notificationsOn(value: ByteArray): Boolean = value.isNotEmpty() && (value[0].toInt() and 0x01) != 0

    /**
     * What a discovery found: a characteristic exists only when the service does. The property bits are the ones
     * of `BluetoothGattCharacteristic.getProperties()`, which are those of the GATT specification.
     */
    fun shape(
        service: Boolean,
        toDevice: Int?,
        fromDevice: Int?,
    ): GattShape =
        if (service) {
            GattShape(true, toDevice, fromDevice)
        } else {
            GattShape(false, null, null)
        }
}

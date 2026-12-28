package dev.tpp.android.bluetooth.gatt

/** The UUIDs of the service and of the two characteristics that a [GattClient] works with, as canonical strings. */
public data class GattProfile(
    /** The service that holds the two characteristics. */
    public val service: String,
    /** The characteristic "to device": the central writes one packet per write, without response. */
    public val toDevice: String,
    /** The characteristic "from device": the peripheral sends one packet per notification. */
    public val fromDevice: String,
)

/** The milliseconds of a monotonic clock, never negative; the client reads no other clock. */
public fun interface GattClock {
    /** Returns the time now in milliseconds. */
    public fun nowMs(): Long
}

/** The UUID of the descriptor and the property bits that a [GattClient] needs; the bits are the ones of Android. */
public object GattIds {
    /** The client characteristic configuration descriptor that enables the notifications. */
    public const val CCCD: String = "00002902-0000-1000-8000-00805F9B34FB"

    /** The property bit Write Without Response. */
    public const val PROPERTY_WRITE_WITHOUT_RESPONSE: Int = 0x04

    /** The property bit Notify. */
    public const val PROPERTY_NOTIFY: Int = 0x10
}

/** What the stack answers to a write: it took the unit, it refuses it for now (busy), or the write failed. */
public enum class WriteResult {
    /** The stack took the unit; the completion comes through [GattCallback.onWriteCompleted]. */
    ACCEPTED,

    /** The stack cannot take it now (busy): nothing was queued, ask again later with the same bytes. */
    REFUSED_NOW,

    /** The write cannot be done (no connection, no such characteristic). */
    FAILED,
}

/**
 * What the service discovery found. A property is null when the characteristic is missing; otherwise it is the
 * property bits of the characteristic.
 *
 * @property service the service exists
 * @property toDeviceProperties the properties of "to device", or null
 * @property fromDeviceProperties the properties of "from device", or null
 */
public data class GattShape(
    public val service: Boolean,
    public val toDeviceProperties: Int?,
    public val fromDeviceProperties: Int?,
)

/**
 * All that the transport needs from a platform, shaped after Android's BluetoothGatt. Every operation that returns
 * a Boolean says whether the stack accepted the request; its result comes later through the [GattCallback] given to
 * [connect]. The transport never asks for an operation while another one is outstanding (connect, discover, MTU,
 * descriptor write, each write until its completion). [release] may come at any time.
 */
public interface Gatt {
    /** False while Bluetooth is switched off. */
    public val bluetoothOn: Boolean

    /**
     * The bond of the phone with the device now. The client reads it once when a step fails, to name the cause (see
     * [GattFailure.StaleBond]); it never asks the stack to create or remove a bond. A stack that cannot say gives NONE.
     */
    public val bond: GattBond get() = GattBond.NONE

    /** Starts a connection; [callback] receives the events of this connection only. False: the stack refused. */
    public fun connect(callback: GattCallback): Boolean

    /** Starts the discovery of the services. */
    public fun discoverServices(): Boolean

    /** Asks for the ATT MTU [attMtu]; the answer is [GattCallback.onMtuChanged]. */
    public fun requestMtu(attMtu: Int): Boolean

    /** What the last discovery found. */
    public fun shape(): GattShape

    /** Enables the notifications of "from device" (the local switch and the write of the CCCD). */
    public fun enableNotifications(): Boolean

    /** Hands one packet to the stack as a write without response to "to device". */
    public fun writeWithoutResponse(unit: ByteArray): WriteResult

    /** Disconnects and closes the current connection at once, and ignores its later callbacks. Idempotent. */
    public fun release()
}

/** The callbacks of one connection, after BluetoothGattCallback. They may come from any thread. */
public interface GattCallback {
    /** The connection is up ([connected]) or down, with the stack's [status] (0 is success). */
    public fun onConnectionState(
        connected: Boolean,
        status: Int,
    )

    /** The discovery ended with [status]. */
    public fun onServicesDiscovered(status: Int)

    /** The ATT MTU is [attMtu] (asked for or agreed by the stack on its own), with [status]. */
    public fun onMtuChanged(
        attMtu: Int,
        status: Int,
    )

    /** The CCCD write ended; [enabled] is what it wrote (false: the notifications are switched off, Q106). */
    public fun onDescriptorWritten(
        enabled: Boolean,
        status: Int,
    )

    /** A notification of "from device" arrived with these bytes. */
    public fun onCharacteristicChanged(value: ByteArray)

    /** A write without response was completed by the stack with [status]. */
    public fun onWriteCompleted(status: Int)

    /** The peripheral says that its services changed (Q106). */
    public fun onServiceChanged()
}

/** What the user has granted (Android: BLUETOOTH_SCAN and BLUETOOTH_CONNECT). */
public interface Permissions {
    /** Scanning is allowed. */
    public val scan: Boolean

    /** Connecting is allowed. */
    public val connect: Boolean
}

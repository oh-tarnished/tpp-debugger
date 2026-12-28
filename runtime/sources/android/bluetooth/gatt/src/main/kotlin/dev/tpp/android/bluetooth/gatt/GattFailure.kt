package dev.tpp.android.bluetooth.gatt

/** The states of the central transport. */
public enum class GattState {
    /** Created, nothing asked yet. */
    IDLE,

    /** Waiting for the connection. */
    CONNECTING,

    /** Waiting for the discovery of the services. */
    DISCOVERING,

    /** Waiting for the ATT MTU. */
    MTU_EXCHANGE,

    /** Waiting for the CCCD write. */
    SUBSCRIBING,

    /** Notifications are enabled: the transport is up. */
    UP,

    /** Waiting before the next attempt. */
    BACKOFF,

    /** Closed for good. */
    CLOSED,
}

/** The steps that have a timeout and can fail. */
public enum class GattStep {
    /** Connect. */
    CONNECT,

    /** Discover the services. */
    DISCOVER,

    /** Exchange the MTU. */
    MTU,

    /** Enable the notifications. */
    SUBSCRIBE,

    /** Write a unit. */
    WRITE,
}

/** The two characteristics of the binding. */
public enum class GattCharacteristic {
    /** The one that the central writes. */
    TO_DEVICE,

    /** The one that notifies. */
    FROM_DEVICE,
}

/** A permission that the transport needs. */
public enum class GattPermission {
    /** Scan. */
    SCAN,

    /** Connect. */
    CONNECT,
}

/**
 * Why an attempt ended. The client reports a failure once, in [GattClient.failure], and the Down of the
 * connection that it ended carries it in [GattClientEvent.Down.failure].
 */
public sealed interface GattFailure {
    /** What a person should do about this failure, or null when there is nothing to say beyond its name. */
    public val hint: String? get() = null

    /** A permission is not granted. */
    public data class PermissionMissing(
        /** The permission. */
        public val permission: GattPermission,
    ) : GattFailure

    /** Bluetooth is off. */
    public data object BluetoothOff : GattFailure

    /** The stack refused to start [step]. */
    public data class Refused(
        /** The step. */
        public val step: GattStep,
    ) : GattFailure

    /** [step] did not end in time. */
    public data class TimedOut(
        /** The step. */
        public val step: GattStep,
    ) : GattFailure

    /** [step] ended with a status that is not success. */
    public data class StepFailed(
        /** The step. */
        public val step: GattStep,
        /** The status of the stack. */
        public val status: Int,
    ) : GattFailure

    /** The connection ended with [status]. */
    public data class Disconnected(
        /** The status of the stack. */
        public val status: Int,
    ) : GattFailure

    /** The peripheral has no such service. */
    public data object ServiceMissing : GattFailure

    /** The service has no characteristic [which]. */
    public data class CharacteristicMissing(
        /** The characteristic. */
        public val which: GattCharacteristic,
    ) : GattFailure

    /** The characteristic [which] lacks the property that the binding needs. */
    public data class PropertyMissing(
        /** The characteristic. */
        public val which: GattCharacteristic,
    ) : GattFailure

    /** The notifications were switched off. */
    public data object NotificationsDisabled : GattFailure

    /** The peripheral reported a change of its services. */
    public data object ServiceChanged : GattFailure

    /**
     * The client did not come up within the limit of [GattClient.giveUpAfter], counted from that call to the first Up
     * over every step, every retry and every wait. It is closed for good. [elapsedMs] is what the clock of the client
     * measured when the limit was noticed, which can be more than [limitMs] when the phone slept; [last] is the last
     * failure of a step, or the timeout of the step that was running when there was none.
     */
    public data class NotUpInTime(
        /** The limit in milliseconds. */
        public val limitMs: Long,
        /** The time from the call to the end of the attempt, in milliseconds of the clock of the client. */
        public val elapsedMs: Long,
        /** The last failure before the end. */
        public val last: GattFailure,
    ) : GattFailure

    /**
     * The phone holds a bond with the device that the device does not accept (for example, the device was flashed
     * after the pairing): [step] ended with [status] twice in a row while the phone was bonded. Retrying does not help.
     */
    public data class StaleBond(
        /** The step that ended. */
        public val step: GattStep,
        /** The status of the stack. */
        public val status: Int,
    ) : GattFailure {
        override val hint: String
            get() =
                "the phone holds a bond with this device that the device does not accept ($step ended with status " +
                    "$status): forget the device in the phone's Bluetooth settings, then connect again"
    }

    /**
     * The phone was pairing with the device when [step] failed: the peripheral asks for encryption, Android runs the
     * pairing (maybe with a dialog), and the answer of the step waits for it, longer than the timeout of the step.
     */
    public data class Pairing(
        /** The step that failed. */
        public val step: GattStep,
    ) : GattFailure {
        override val hint: String
            get() =
                "the phone was pairing with the device ($step failed meanwhile): finish the pairing on the phone, " +
                    "or give connectTimeout and subscribeTimeoutMs the time that the user needs, then connect again"
    }

    /** A unit longer than the unit size now was handed over. */
    public data class UnitTooLarge(
        /** The size of the unit. */
        public val size: Int,
        /** The unit size. */
        public val limit: Int,
    ) : GattFailure
}

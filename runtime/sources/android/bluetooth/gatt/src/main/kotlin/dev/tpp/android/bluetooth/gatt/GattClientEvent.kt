package dev.tpp.android.bluetooth.gatt

/**
 * One thing that happened to a [GattClient], in the one order in which it happened: a unit is delivered only between
 * an [Up] and the next [Down], and the unit size of an [Up] or a [UnitSize] holds for every unit written after it.
 */
public sealed interface GattClientEvent {
    /**
     * The notifications are enabled: the connection is up.
     *
     * @property unitSize the unit size at this moment, at least 20; it holds for every unit written after this event
     */
    public class Up(
        public val unitSize: Int,
    ) : GattClientEvent

    /**
     * The unit size changed while the connection is up; it holds for every unit written after this event.
     *
     * @property size the new unit size, at least 20
     */
    public class UnitSize(
        public val size: Int,
    ) : GattClientEvent

    /**
     * A notification arrived, as it is, whatever its length.
     *
     * @property bytes the bytes of the notification
     */
    public class Received(
        public val bytes: ByteArray,
    ) : GattClientEvent

    /**
     * The connection ended. It follows an [Up] only.
     *
     * @property failure the failure that ended it; null after [GattClient.close]
     */
    public class Down(
        public val failure: GattFailure? = null,
    ) : GattClientEvent
}

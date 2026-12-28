package dev.tpp.link

/**
 * Why a connection ended, in the words of the transport that ended it (the typed failure of a BLE central, for
 * example). [Link] passes it on and never reads it; it is for the application that owns the transport.
 */
public interface DownReason

/**
 * One thing that happened under a [Link], in the one order in which it happened (api.md section 7). A [Transport]
 * gives all of them through one stream, so that "the unit size is known before the units of that size", "up comes
 * before the first unit" and "a down ends the units of its connection" hold on any dispatcher.
 */
public sealed interface TransportEvent {
    /**
     * The connection is up (spec 4.2; BLE: the notifications are enabled). Every unit up to the next [Down] belongs to
     * this connection. An [Up] without a [Down] before it ends the connection before it.
     *
     * @property unitSize the unit size at this moment, at least 20; it holds for every unit sent after this event
     */
    public class Up(
        public val unitSize: Int,
    ) : TransportEvent

    /**
     * The unit size changed while the connection is up (a larger ATT MTU was agreed, or a smaller one); it holds for
     * every unit sent after this event.
     *
     * @property size the new unit size, at least 20
     */
    public class UnitSize(
        public val size: Int,
    ) : TransportEvent

    /**
     * A unit (boundaries: one unit; a stream: any chunk) arrived. It is delivered only between an [Up] and the next
     * [Down].
     *
     * @property bytes the bytes of the unit
     */
    public class Received(
        public val bytes: ByteArray,
    ) : TransportEvent

    /**
     * The connection ended (spec 4.2). A transport emits it only after an [Up].
     *
     * @property reason why, when the transport knows; null otherwise
     */
    public class Down(
        public val reason: DownReason? = null,
    ) : TransportEvent
}

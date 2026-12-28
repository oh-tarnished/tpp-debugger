package dev.tpp.link

import dev.tpp.link.core.TransportFacts
import kotlinx.coroutines.flow.Flow

/**
 * Everything under a [Link]: BLE GATT, a serial port, UDP or an in-memory pair (api.md section 7). It states the
 * facts of the binding and gives Link one ordered stream of [events], plus [send]; it is small enough that each of
 * them is about a screen of code.
 *
 * [Link] is the only caller: it collects [events] once, in one coroutine, and calls [send] from one coroutine, one
 * unit at a time.
 */
public interface Transport {
    /** The facts of the binding; [TransportFacts.mtu] is the unit size at the start. The facts do not change. */
    public val facts: TransportFacts

    /**
     * Everything that happens, in order: [TransportEvent.Up], [TransportEvent.UnitSize], [TransportEvent.Received] and
     * [TransportEvent.Down]. A transport that is up when Link starts to collect emits its [TransportEvent.Up] first.
     * The order is the contract: a unit is delivered only between an Up and the next Down, and the unit size of an Up
     * or a UnitSize holds for every unit sent after it. The stream is collected once and ends only at [close]; a
     * stream that ends before that, or throws, is a fault of the transport. It must not drop or merge events: its
     * buffer is unbounded, or the transport waits for Link.
     */
    public val events: Flow<TransportEvent>

    /**
     * Hands over one unit and returns when the stack has taken it: a stack that refuses the unit for now (WOULD_BLOCK
     * of api.md section 7) is waited for here, and the unit is kept, never dropped (spec 4.1). When the connection
     * ends meanwhile, or there is none, it returns normally without sending: the [TransportEvent.Down] tells Link.
     * It throws only for a fault of the transport object itself (for example after [close]); Link then closes its
     * session until the next [TransportEvent.Up].
     */
    public suspend fun send(unit: ByteArray)

    /** Releases the transport and ends [events]. [Link] calls it once, when the link is closed or its scope ends. */
    public fun close()
}

/** The clock of a [Link]: milliseconds of a monotonic clock, never negative. The core never reads a clock. */
public fun interface LinkClock {
    /** Returns the time now in milliseconds. */
    public fun nowMs(): Long
}

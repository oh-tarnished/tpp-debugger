package dev.tpp.android.bluetooth.gatt

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Everything the transport shows to the outside; written by the owner coroutine only. The one stream of events is an
 * unbounded channel, so nothing is dropped and the order is the order of the calls here (Q108).
 */
internal class GattOutputs {
    /** The unit size now: 20 until an exchange gave more. It goes out in the Up and in every UnitSize while up. */
    val unitSize = MutableStateFlow(MIN_UNIT)
    val state = MutableStateFlow(GattState.IDLE)
    val failure = MutableStateFlow<GattFailure?>(null)
    val events = Channel<GattClientEvent>(Channel.UNLIMITED)
    val inbox = Inbox(this)
    private var isUp = false

    /** The notifications are enabled: Up with the unit size now, then the notifications held before, in order. */
    fun up() {
        isUp = true
        events.trySend(GattClientEvent.Up(unitSize.value))
        inbox.flush()
    }

    /** The connection ended: Down with its failure. Nothing if the transport was not up. */
    fun down(reason: GattFailure?) {
        if (!isUp) return // Q166
        isUp = false
        events.trySend(GattClientEvent.Down(reason))
    }

    /** The unit size is [size]. While up, a change is an event; before the up, the Up carries it. */
    fun resize(size: Int) {
        if (size == unitSize.value) return
        unitSize.value = size
        if (isUp) events.trySend(GattClientEvent.UnitSize(size))
    }
}

private const val EARLY_LIMIT = 64

/**
 * The notifications. In UP they go out as they are (empty, or longer than the unit size: the reader decides). A
 * notification that arrives while the CCCD write is still outstanding is held and follows the Up in the stream (Q101).
 */
internal class Inbox(
    private val out: GattOutputs,
) {
    private val early = ArrayDeque<ByteArray>()

    /** A notification arrived while the transport is in [state]. */
    fun receive(
        value: ByteArray,
        state: GattState,
    ) {
        if (state == GattState.UP) {
            out.events.trySend(GattClientEvent.Received(value))
        } else if (state == GattState.SUBSCRIBING && early.size < EARLY_LIMIT) {
            early.addLast(value)
        }
    }

    /** Puts the held notifications on the stream, in order. */
    fun flush() {
        while (early.isNotEmpty()) out.events.trySend(GattClientEvent.Received(early.removeFirst()))
    }

    /** Forgets the held notifications. */
    fun clear() {
        early.clear()
    }
}

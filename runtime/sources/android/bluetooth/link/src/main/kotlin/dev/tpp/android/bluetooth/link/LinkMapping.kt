package dev.tpp.android.bluetooth.link

import dev.tpp.android.bluetooth.gatt.GattClientEvent
import dev.tpp.link.TransportEvent

/** The event of Link that says what this event of the GATT client says. */
internal fun GattClientEvent.toTransportEvent(): TransportEvent =
    when (this) {
        is GattClientEvent.Up -> TransportEvent.Up(unitSize)
        is GattClientEvent.UnitSize -> TransportEvent.UnitSize(size)
        is GattClientEvent.Received -> TransportEvent.Received(bytes)
        is GattClientEvent.Down -> TransportEvent.Down(failure?.let { BluetoothDown(it) })
    }

package dev.tpp.android.bluetooth.link

import dev.tpp.android.bluetooth.gatt.GattClient
import dev.tpp.android.bluetooth.gatt.GattClientEvent
import dev.tpp.android.bluetooth.gatt.GattFailure
import dev.tpp.android.bluetooth.gatt.GattState
import dev.tpp.link.DownReason
import dev.tpp.link.Transport
import dev.tpp.link.TransportEvent
import dev.tpp.link.core.TransportFacts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

private const val INITIAL_UNIT = 20

/**
 * The BLE central of Link (spec 4.6) as a [Transport], over a [GattClient]. The client does the work (the state
 * machine, the MTU, the write queue, the backoff); this class gives its events and failures to Link in Link's words:
 * an event of the client becomes the [TransportEvent] of the same name, and the [GattFailure] that ended a connection
 * is the [DownReason] of its Down, as a [BluetoothDown].
 *
 * A client that is up when the stream starts has had its Up read by an earlier link: this stream starts with an Up of
 * the unit size now, and the Up that may still wait in the client is not given again.
 *
 * @property client the GATT client; it holds the state, the failure and the unit size for the application
 * @param owned whether [close] closes the [client]; false leaves it as it was, for a client that the caller keeps
 */
public class BleLinkTransport(
    public val client: GattClient,
    private val owned: Boolean = true,
) : Transport {
    override val facts: TransportFacts = TransportFacts(mtu = INITIAL_UNIT)

    override val events: Flow<TransportEvent> =
        flow {
            var up = client.state.value == GattState.UP
            if (up) emit(TransportEvent.Up(client.unitSize.value))
            client.events.collect { event ->
                if (event !is GattClientEvent.Up || !up) emit(event.toTransportEvent())
                if (event is GattClientEvent.Up) up = true
                if (event is GattClientEvent.Down) up = false
            }
        }

    override suspend fun send(unit: ByteArray): Unit = client.send(unit)

    override fun close() {
        if (owned) client.close()
    }
}

/**
 * Why a connection of the BLE central ended, as Link's [DownReason]: the failure of the GATT client. Link passes it on
 * and never reads it.
 *
 * @property failure the failure of the client
 */
public data class BluetoothDown(
    public val failure: GattFailure,
) : DownReason

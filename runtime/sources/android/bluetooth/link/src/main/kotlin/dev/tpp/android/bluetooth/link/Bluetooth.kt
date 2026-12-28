package dev.tpp.android.bluetooth.link

import dev.tpp.android.bluetooth.gatt.GattClient
import dev.tpp.android.bluetooth.gatt.GattFailure
import dev.tpp.android.bluetooth.gatt.GattState
import dev.tpp.link.ConnectFailed
import dev.tpp.link.Link
import dev.tpp.link.Ownership
import dev.tpp.link.core.LinkConfig
import dev.tpp.link.startLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The factories of a link over a BLE central (spec 4.6), in the pair of runtime-go: connect owns the GATT client, so
 * that [Link.close] closes it; [use] borrows a client of the caller and never closes it. Both return a [Link], so that
 * changing the transport changes one line. An application calls `Bluetooth.connect(context, device, ...)` (the
 * extension of the Android library of this member: import `dev.tpp.android.bluetooth.link.connect`), which dials and
 * owns, or `Bluetooth.use(client, ...)`, which borrows. The member [connect] of this object, which takes a client
 * that is already built, is marked [AndroidLibraryApi]: only that extension and the tests of this member call it.
 */
public object Bluetooth {
    /**
     * For the Android library of this member only (see [AndroidLibraryApi]): an application calls the extension
     * `Bluetooth.connect(context, device, ...)`, which builds the client and calls this.
     *
     * Takes [client] as the link's own and returns when it is up for the first time: connected, discovered and
     * subscribed. [Link.close] closes the client. If it does not come up, [client] is closed and [ConnectFailed] says
     * why: the permission that is missing (grant it and connect again), or [BluetoothOptions.connectTimeout] with the
     * last failure of the client. Cancelling the caller closes the client too.
     *
     * @param client a client that was made for this link and is not closed
     * @param config the settings of the core
     * @param scope the scope of the link
     * @param options the connect timeout and the options of the link; without options of the link, the link counts time
     *   in the clock of [client]
     * @throws ConnectFailed when the client does not come up
     */
    @AndroidLibraryApi
    public suspend fun connect(
        client: GattClient,
        config: LinkConfig,
        scope: CoroutineScope,
        options: BluetoothOptions = BluetoothOptions(),
    ): Link {
        var started = false
        try {
            client.giveUpAfter(options.connectTimeout.inWholeMilliseconds.coerceAtLeast(1))
            awaitUp(client, options.connectTimeout)
            val transport = BleLinkTransport(client, owned = true)
            val link = startLink(scope, config, transport, Ownership.OWNED, options.linkOptionsFor(client))
            started = true
            return link
        } finally {
            if (!started) client.close()
        }
    }

    /**
     * Starts a link over a [client] that the caller made and keeps: it returns at once, the link is connecting until
     * the client is up (see [Link.state]), and [Link.close] sends the CLOSE and leaves the client as it was (up, and
     * open), so that another link can use it. Nothing else may collect [GattClient.events] while the link runs.
     *
     * @param client the client of the caller
     * @param config the settings of the core
     * @param scope the scope of the link
     * @param options the options of the link ([BluetoothOptions.gatt] and the connect timeout are ignored); without
     *   options of the link, the link counts time in the clock of [client]
     */
    public fun use(
        client: GattClient,
        config: LinkConfig,
        scope: CoroutineScope,
        options: BluetoothOptions = BluetoothOptions(),
    ): Link {
        val transport = BleLinkTransport(client, owned = false)
        return startLink(scope, config, transport, Ownership.OWNED, options.linkOptionsFor(client))
    }
}

/** How long after the limit the timer of this coroutine ends the wait, if the client did not: it is only a net. */
private val NET = 2.seconds

private suspend fun awaitUp(
    client: GattClient,
    timeout: Duration,
) {
    val reached =
        withTimeoutOrNull(timeout + NET) {
            combine(client.state, client.failure) { state, failure -> state to failure }
                .first { (state, failure) -> state != GattState.IDLE && stops(state, failure) }
        }
    val refusal = refusal(reached?.first, client.failure.value, timeout)
    if (refusal != null) throw refusal
}

private fun stops(
    state: GattState,
    failure: GattFailure?,
): Boolean =
    state == GattState.UP ||
        state == GattState.CLOSED ||
        failure is GattFailure.PermissionMissing ||
        failure is GattFailure.StaleBond

package dev.tpp.android.bluetooth.link

import dev.tpp.android.bluetooth.gatt.GattClient
import dev.tpp.android.bluetooth.gatt.GattConfig
import dev.tpp.link.ConnectFailed
import dev.tpp.link.LinkClock
import dev.tpp.link.LinkOptions
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val DEFAULT_CONNECT_TIMEOUT = 30.seconds

/**
 * What a program chooses about a link over BLE; every value has a default.
 *
 * @property gatt the settings of the GATT client (timeouts of its steps, backoff, the largest unit); [Bluetooth.use]
 *   ignores it, because the client is already made
 * @property link the clock, the nonces and the buffers of the link. Null, the default, means the defaults of
 *   [LinkOptions] with the clock of the client ([GattClient.clock]), so that the link and the client count time
 *   alike: on Android, `SystemClock.elapsedRealtime`. A caller who passes [LinkOptions] chooses the clock too, because
 *   [LinkOptions] has a clock of its own (by default `System.nanoTime`, which stops in deep sleep on Android): pass
 *   `AndroidLinkClock` there
 * @property connectTimeout the one limit of [Bluetooth.connect], from the call to the first Up (connected, discovered
 *   and subscribed). It covers every step, every retry after a failed step, every backoff wait, and a pairing that the
 *   phone runs meanwhile; the timeouts of the steps (see [GattConfig]) only decide when a step is tried again inside
 *   it. It is counted in the clock of the client, which runs while the phone sleeps, so it is noticed at the first
 *   timer or event after a wake. At the limit the connection is released, the client is closed, and [ConnectFailed]
 *   names the limit, the time measured and the last failure. It does not grow while a pairing dialog is open: a
 *   program whose peripheral needs pairing sets it, and [GattConfig.subscribeTimeoutMs], to what the user needs.
 *   Positive
 */
public class BluetoothOptions(
    public val gatt: GattConfig = GattConfig(),
    public val link: LinkOptions? = null,
    public val connectTimeout: Duration = DEFAULT_CONNECT_TIMEOUT,
) {
    init {
        require(connectTimeout.isPositive()) { "connectTimeout $connectTimeout is not positive" }
    }
}

/** The options of the link to start over [client]: the caller's, or the defaults with the clock of the client. */
internal fun BluetoothOptions.linkOptionsFor(client: GattClient): LinkOptions =
    link ?: LinkOptions(clock = LinkClock { client.clock.nowMs() })

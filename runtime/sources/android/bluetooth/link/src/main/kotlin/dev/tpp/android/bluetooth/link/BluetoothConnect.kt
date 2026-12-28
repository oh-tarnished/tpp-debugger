package dev.tpp.android.bluetooth.link

import android.bluetooth.BluetoothDevice
import android.content.Context
import dev.tpp.android.bluetooth.gatt.GattClient
import dev.tpp.android.bluetooth.platform.AndroidClock
import dev.tpp.android.bluetooth.platform.AndroidGatt
import dev.tpp.android.bluetooth.platform.AndroidPermissions
import dev.tpp.link.Link
import dev.tpp.link.core.LinkConfig
import kotlinx.coroutines.CoroutineScope

/**
 * Connects to [device] and returns the [Link] over it (api.md section 1.3), which owns the connection: [Link.close]
 * closes it. It returns when the peripheral is connected, discovered and subscribed for the first time, and throws
 * [dev.tpp.link.ConnectFailed] when it does not come up (the permission BLUETOOTH_CONNECT is missing, or
 * [BluetoothOptions.connectTimeout] ran out); nothing stays open then. The application needs BLUETOOTH_CONNECT before
 * (see [AndroidPermissions]). After the first connection the client reconnects by itself (backoff), and the link
 * follows its state. This is the connect of [Bluetooth] with the client made from the device.
 *
 * @param context any context; its application context is kept
 * @param device the peripheral, for example from [LinkScanner.scan]
 * @param config the settings of the core
 * @param scope the scope of the link and of the client
 * @param options the settings of the client, the connect timeout and the options of the link; without options of the
 *   link, the link counts time in the clock of the client ([AndroidClock])
 */
@OptIn(AndroidLibraryApi::class)
public suspend fun Bluetooth.connect(
    context: Context,
    device: BluetoothDevice,
    config: LinkConfig,
    scope: CoroutineScope,
    options: BluetoothOptions = BluetoothOptions(),
): Link {
    val client =
        GattClient(
            gatt = AndroidGatt(context, device, LinkProfile.PROFILE),
            permissions = AndroidPermissions(context),
            clock = AndroidClock,
            scope = scope,
            config = options.gatt,
        )
    return connect(client, config, scope, options)
}

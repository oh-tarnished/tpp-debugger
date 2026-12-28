package dev.tpp.android.bluetooth.link

import dev.tpp.android.bluetooth.gatt.GattFailure

/**
 * The cause of a [dev.tpp.link.ConnectFailed] when the GATT client named what went wrong (see [GattFailure.hint]): a
 * program reads [failure] to tell the cases apart, and its message is the hint, which says what to do.
 *
 * @property failure the failure that the client named, for example [GattFailure.StaleBond]
 */
public class BluetoothCause(
    public val failure: GattFailure,
) : Exception(failure.hint ?: failure.toString())

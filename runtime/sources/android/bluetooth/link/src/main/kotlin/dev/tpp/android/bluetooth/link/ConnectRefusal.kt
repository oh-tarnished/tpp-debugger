package dev.tpp.android.bluetooth.link

import dev.tpp.android.bluetooth.gatt.GattFailure
import dev.tpp.android.bluetooth.gatt.GattState
import dev.tpp.link.ConnectFailed
import kotlin.time.Duration

/** Why the client is not up: null when it is. [state] is null when the net of the timer ended the wait. */
internal fun refusal(
    state: GattState?,
    failure: GattFailure?,
    timeout: Duration,
): ConnectFailed? =
    when {
        state == null -> notUp(timeout, failure, null)
        failure is GattFailure.PermissionMissing -> ConnectFailed("the permission ${failure.permission} is missing")
        failure is GattFailure.StaleBond -> ConnectFailed(failure.hint, BluetoothCause(failure))
        failure is GattFailure.NotUpInTime -> notUp(timeout, failure.last, failure.elapsedMs)
        state == GattState.CLOSED -> ConnectFailed("the GATT client was closed before it came up")
        else -> null
    }

/** The limit ran out: the message names the limit, the time that the clock measured, the last failure and its hint. */
private fun notUp(
    timeout: Duration,
    last: GattFailure?,
    elapsedMs: Long?,
): ConnectFailed {
    val measured = elapsedMs?.let { "measured $it ms on the clock of the client; " }.orEmpty()
    val hint = last?.hint?.let { ". $it" }.orEmpty()
    val message = "the device did not come up within $timeout (${measured}last failure: $last)$hint"
    return ConnectFailed(message, last?.hint?.let { BluetoothCause(last) })
}

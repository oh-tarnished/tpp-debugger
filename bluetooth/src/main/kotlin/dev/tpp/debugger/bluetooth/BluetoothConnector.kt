package dev.tpp.debugger.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.Context
import dev.tpp.android.bluetooth.gatt.GattClient
import dev.tpp.android.bluetooth.gatt.GattConfig
import dev.tpp.android.bluetooth.gatt.GattFailure
import dev.tpp.android.bluetooth.gatt.GattState
import dev.tpp.android.bluetooth.link.BleLinkTransport
import dev.tpp.android.bluetooth.link.BluetoothDown
import dev.tpp.android.bluetooth.link.LinkProfile
import dev.tpp.android.bluetooth.platform.AndroidClock
import dev.tpp.android.bluetooth.platform.AndroidGatt
import dev.tpp.android.bluetooth.platform.AndroidPermissions
import dev.tpp.debugger.engine.session.ConnectProblem
import dev.tpp.debugger.engine.session.Connector
import dev.tpp.debugger.engine.session.ProblemKind
import dev.tpp.debugger.engine.session.Target
import dev.tpp.link.DownReason
import dev.tpp.link.Link
import dev.tpp.link.LinkClock
import dev.tpp.link.LinkOptions
import dev.tpp.link.Ownership
import dev.tpp.link.Transport
import dev.tpp.link.core.LinkConfig
import dev.tpp.link.startLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val LIMIT_MS = 30_000L
private const val NET_MS = 2_000L

/**
 * Connects to a device over Bluetooth Low Energy. It does what Bluetooth.connect of the Link runtime does, with one
 * difference: the app watches the transport. That connect has no place for it, which is why this one exists.
 */
class BluetoothConnector(
    context: Context,
) : Connector {
    private val context: Context = context.applicationContext

    override suspend fun connect(
        target: Target,
        config: LinkConfig,
        scope: CoroutineScope,
        watch: (Transport) -> Transport,
    ): Link {
        val client =
            GattClient(
                gatt = AndroidGatt(context, target.handle as BluetoothDevice, LinkProfile.PROFILE),
                permissions = AndroidPermissions(context),
                clock = AndroidClock,
                scope = scope,
                config = GattConfig(),
            )
        var started = false
        try {
            client.giveUpAfter(LIMIT_MS)
            awaitUp(client)
            val transport = watch(BleLinkTransport(client, owned = true))
            val options = LinkOptions(clock = LinkClock { client.clock.nowMs() })
            val link = startLink(scope, config, transport, Ownership.OWNED, options)
            started = true
            return link
        } finally {
            if (!started) client.close()
        }
    }

    override fun explain(reason: DownReason): ConnectProblem =
        if (reason is BluetoothDown) problemOf(reason.failure) else ConnectProblem(reason.toString(), ProblemKind.OTHER)

    private suspend fun awaitUp(client: GattClient) {
        val state =
            withTimeoutOrNull(LIMIT_MS + NET_MS) {
                combine(client.state, client.failure) { state, failure -> state to failure }.first(::settled).first
            }
        if (state == GattState.UP) return
        throw problemOf(client.failure.value)
    }

    private fun settled(now: Pair<GattState, GattFailure?>): Boolean {
        val (state, failure) = now
        return state == GattState.UP || state == GattState.CLOSED || (state != GattState.IDLE && endsIt(failure))
    }

    private fun endsIt(failure: GattFailure?) =
        failure is GattFailure.PermissionMissing || failure is GattFailure.StaleBond || failure is GattFailure.BluetoothOff
}

package dev.tpp.android.bluetooth.gatt

import kotlinx.coroutines.CompletableDeferred

/** What a [GattCallback] reports, as data. */
internal sealed interface CallbackEvent {
    data class Connection(
        val connected: Boolean,
        val status: Int,
    ) : CallbackEvent

    data class Discovered(
        val status: Int,
    ) : CallbackEvent

    data class MtuChanged(
        val attMtu: Int,
        val status: Int,
    ) : CallbackEvent

    data class Descriptor(
        val enabled: Boolean,
        val status: Int,
    ) : CallbackEvent

    class Changed(
        val value: ByteArray,
    ) : CallbackEvent

    data class Written(
        val status: Int,
    ) : CallbackEvent

    data object ServiceChanged : CallbackEvent
}

/** What the owner coroutine takes from its channel. */
internal sealed interface Input {
    /** An event of the connection number [generation]; the owner drops it when that connection is gone. */
    class FromGatt(
        val generation: Int,
        val event: CallbackEvent,
    ) : Input

    /** A unit to write; [done] completes exactly once. */
    class Send(
        val unit: ByteArray,
        val done: CompletableDeferred<Unit>,
    ) : Input

    /** The client must be up [ms] after [from] (a time of its clock), or give up. */
    class Limit(
        val from: Long,
        val ms: Long,
    ) : Input

    data object RetryNow : Input

    data object Close : Input
}

/** The callback of one connection: tags every event with the number of the connection and posts it. */
internal class GattEvents(
    private val generation: Int,
    private val sink: (Input) -> Unit,
) : GattCallback {
    private fun post(event: CallbackEvent) = sink(Input.FromGatt(generation, event))

    override fun onConnectionState(
        connected: Boolean,
        status: Int,
    ) = post(CallbackEvent.Connection(connected, status))

    override fun onServicesDiscovered(status: Int) = post(CallbackEvent.Discovered(status))

    override fun onMtuChanged(
        attMtu: Int,
        status: Int,
    ) = post(CallbackEvent.MtuChanged(attMtu, status))

    override fun onDescriptorWritten(
        enabled: Boolean,
        status: Int,
    ) = post(CallbackEvent.Descriptor(enabled, status))

    override fun onCharacteristicChanged(value: ByteArray) = post(CallbackEvent.Changed(value.copyOf()))

    override fun onWriteCompleted(status: Int) = post(CallbackEvent.Written(status))

    override fun onServiceChanged() = post(CallbackEvent.ServiceChanged)
}

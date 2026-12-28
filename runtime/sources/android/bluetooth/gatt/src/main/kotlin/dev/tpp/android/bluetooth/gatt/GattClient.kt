package dev.tpp.android.bluetooth.gatt

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The central (phone) side of a GATT binding, over a [Gatt] of the platform. One coroutine in [scope] owns the state
 * machine IDLE, CONNECTING, DISCOVERING, MTU_EXCHANGE, SUBSCRIBING, UP, BACKOFF, CLOSED (a timeout per step); it
 * connects at once, and after every failed step or lost connection it waits (backoff with a cap and seeded jitter)
 * and starts again with a fresh discovery and subscription, until [close]. The callbacks of the [Gatt] may come from
 * any thread: they only post to the owner.
 *
 * [events] is the one ordered stream: [GattClientEvent.Up] when the notifications are enabled, with the unit size at
 * that moment (20, or what the exchange gave before; ATT_MTU - 3, at least 20, at most [GattConfig.maxUnit]); then
 * the notifications that were held until then, in order; [GattClientEvent.UnitSize] for each change while up, before
 * a unit of that size is handed to the stack; [GattClientEvent.Received] for each notification, as it is, whatever
 * its length; [GattClientEvent.Down] when the connection ends, with the [GattFailure] that ended it (null after
 * [close]). The stream stays open across connections and ends at [close]. [send] returns when the stack completed the
 * write; a unit that the stack refuses now is kept and offered again. If the connection ends while a unit is in hand,
 * [send] returns without sending it: the loss is the Down.
 *
 * @param gatt the platform
 * @param permissions what the user granted
 * @param clock the milliseconds that the timeouts count in (the same clock as the scope's delays);
 * @param scope where the owner coroutine runs
 * @param config the settings
 */
public class GattClient(
    gatt: Gatt,
    permissions: Permissions,
    clock: GattClock,
    scope: CoroutineScope,
    config: GattConfig = GattConfig(),
) {
    private val out = GattOutputs()
    private val inputs = Channel<Input>(Channel.UNLIMITED)
    private val machine = Machine(gatt, permissions, config, clock, out) { inputs.trySend(it) }

    /** The clock that the timeouts of this client count in, as it was given; a link over it reads the same clock. */
    public val clock: GattClock = clock

    /** Everything that happens, in order. The flow is collected once; it ends at [close]. */
    public val events: Flow<GattClientEvent> = out.events.receiveAsFlow()

    /** The unit size now, for the application's information; the events carry every change. */
    public val unitSize: StateFlow<Int> = out.unitSize.asStateFlow()

    /** The state of the machine. */
    public val state: StateFlow<GattState> = out.state.asStateFlow()

    /** Why the last attempt failed; null once the transport is up. An equal failure is not reported twice. */
    public val failure: StateFlow<GattFailure?> = out.failure.asStateFlow()

    init {
        val owner =
            scope.launch {
                machine.attempt()
                while (!machine.finished) {
                    val wake = machine.nextWake
                    val input =
                        if (wake == NEVER) {
                            inputs.receive()
                        } else {
                            withTimeoutOrNull((wake - clock.nowMs()).coerceAtLeast(0)) { inputs.receive() }
                        }
                    if (input === Input.Close) break
                    if (input == null) machine.onTimer() else machine.handle(input)
                }
            }
        owner.invokeOnCompletion { release() }
    }

    /** Hands over one unit and returns when the stack completed the write, or when the connection ended. */
    public suspend fun send(unit: ByteArray) {
        val done = CompletableDeferred<Unit>()
        check(inputs.trySend(Input.Send(unit.copyOf(), done)).isSuccess) { "the transport is closed" }
        done.await()
    }

    /**
     * The client gives up if it is not up [limitMs] after this call, counted in its clock over every step, every
     * retry and every wait: it releases the connection, closes for good, and [failure] says
     * [GattFailure.NotUpInTime] with the last failure. The limit ends at the first Up; a client that is up already
     * keeps none. The clock runs while the phone sleeps and the timers of coroutines do not, so the limit is noticed at
     * the first timer or event after the wake. Without this call a client retries until [close].
     */
    public fun giveUpAfter(limitMs: Long) {
        require(limitMs > 0) { "limitMs $limitMs is not positive" }
        inputs.trySend(Input.Limit(clock.nowMs(), limitMs))
    }

    /** Skips the wait of a backoff: the next attempt starts now (Bluetooth was switched on, a permission granted). */
    public fun retryNow() {
        inputs.trySend(Input.RetryNow)
    }

    /** Closes for good: releases the connection, ends [events], and fails the sends that wait. */
    public fun close() {
        inputs.trySend(Input.Close)
    }

    private fun release() {
        machine.shutdown()
        inputs.close()
        val closed = IllegalStateException("the transport is closed")
        while (true) {
            val input = inputs.tryReceive().getOrNull() ?: break
            if (input is Input.Send) input.done.completeExceptionally(closed)
        }
    }
}

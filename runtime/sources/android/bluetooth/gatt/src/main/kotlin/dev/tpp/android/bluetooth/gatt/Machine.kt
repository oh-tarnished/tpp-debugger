package dev.tpp.android.bluetooth.gatt

import dev.tpp.android.bluetooth.gatt.GattState.BACKOFF
import dev.tpp.android.bluetooth.gatt.GattState.UP

private val ACTIVE = GattState.CONNECTING..UP

/**
 * The state machine of one transport. Only the owner coroutine calls it, so nothing here is thread-safe or needs to
 * be. Every operation that it asks of the stack is asked in one state, and the next one only after the event that
 * ended it; a late event of an earlier connection carries an old generation and is dropped.
 */
internal class Machine(
    private val gatt: Gatt,
    private val permissions: Permissions,
    private val config: GattConfig,
    private val clock: GattClock,
    private val out: GattOutputs,
    private val sink: (Input) -> Unit,
) {
    private val inbox = out.inbox
    private val handshake = Handshake(gatt, config, out)
    private val writer = Writer(gatt, config, clock, out) { fail(it) }
    private val backoff = Backoff(config)
    private val limit = FirstUpLimit(clock)
    private val bonds = BondWatch(gatt)
    private var generation = 0
    private var held = false
    private var deadline = NEVER

    /** True once the client has ended for good by itself (the limit): the owner stops. */
    var finished = false
        private set
    private var state = GattState.IDLE
        set(value) {
            field = value
            out.state.value = value
        }

    /** One input of the owner's channel. */
    fun handle(input: Input) {
        when (input) {
            is Input.FromGatt -> if (input.generation == generation && state in ACTIVE) event(input.event)
            is Input.Send -> if (state == UP) writer.enqueue(input.unit, input.done) else input.done.complete(Unit)
            is Input.Limit -> if (state != UP) limit.begin(input.from, input.ms)
            Input.RetryNow -> if (state == BACKOFF) attempt()
            Input.Close -> Unit
        }
        if (waiting(state) && limit.reached()) giveUp()
    }

    /** The time of the next timer, or [NEVER]. */
    val nextWake: Long get() = if (state == UP) writer.nextWake() else minOf(deadline, limit.at)

    /** A timer is due: the step ran out of time, the backoff ended, or a write needs attention. */
    fun onTimer() {
        val now = clock.nowMs()
        if (waiting(state) && limit.reached()) {
            giveUp()
        } else if (state == UP) {
            writer.onTimer(now)
        } else if (now >= deadline) {
            // Q102: a missing answer to the MTU request is not a failure
            when (state) {
                BACKOFF -> attempt()
                GattState.MTU_EXCHANGE -> enter(GattState.SUBSCRIBING)
                else -> fail(GattFailure.TimedOut(stepOf(state)))
            }
        }
    }

    /** Starts an attempt: the first one, or the one after a backoff. */
    fun attempt() {
        val blocked = blocker(gatt, permissions, config)
        if (blocked != null) {
            fail(blocked)
        } else {
            generation++
            out.unitSize.value = MIN_UNIT // Q105: a connection starts at ATT_MTU 23
            held = true
            state = GattState.CONNECTING
            deadline = clock.nowMs() + config.connectTimeoutMs
            if (!gatt.connect(GattEvents(generation, sink))) fail(GattFailure.Refused(GattStep.CONNECT))
        }
    }

    /** Closes for good: releases the connection once, completes every unit, ends the event stream. */
    fun shutdown() {
        teardown(IllegalStateException("the transport is closed"), null)
        state = GattState.CLOSED
        deadline = NEVER
        out.events.close()
    }

    private fun event(event: CallbackEvent) {
        when (event) {
            is CallbackEvent.Changed -> inbox.receive(event.value, state)
            is CallbackEvent.Written -> writer.completed(event.status)
            CallbackEvent.ServiceChanged -> if (state != GattState.CONNECTING) fail(GattFailure.ServiceChanged)
            else -> apply(handshake.on(state, event))
        }
    }

    private fun apply(outcome: Outcome) {
        when (outcome) {
            is Outcome.To -> enter(outcome.state)
            is Outcome.Fail -> fail(outcome.failure)
            Outcome.Stay -> Unit
        }
    }

    private fun enter(next: GattState) {
        state = next
        deadline = if (next == UP) NEVER else clock.nowMs() + config.timeoutOf(next)
        if (next == UP) {
            limit.clear()
            bonds.reset()
            out.failure.value = null
            backoff.reset()
            out.up()
        } else {
            apply(handshake.begin(next))
        }
    }

    private fun fail(failure: GattFailure) {
        val step = if (state in GattState.CONNECTING..GattState.SUBSCRIBING) stepOf(state) else null
        val named = bonds.name(failure, step)
        out.failure.value = named
        teardown(null, named)
        state = BACKOFF
        deadline = clock.nowMs() + backoff.next()
    }

    /** The limit of the first Up is reached: everything is released, the client is closed, the failure says why. */
    private fun giveUp() {
        val failure = limit.failure(out.failure.value ?: GattFailure.TimedOut(stepOf(state)))
        out.failure.value = failure
        teardown(null, failure)
        state = GattState.CLOSED
        deadline = NEVER
        limit.clear()
        finished = true
        out.events.close()
    }

    /** The connection ends: "down" first, then the units in hand complete, then the stack releases it, once. */
    private fun teardown(
        error: Throwable?,
        reason: GattFailure?,
    ) {
        out.down(reason)
        writer.abort(error)
        inbox.clear()
        generation++ // the callbacks of the connection that goes are late from now on
        if (held) {
            held = false
            gatt.release()
        }
    }
}

private fun blocker(
    gatt: Gatt,
    permissions: Permissions,
    config: GattConfig,
): GattFailure? =
    when {
        !permissions.connect -> GattFailure.PermissionMissing(GattPermission.CONNECT)
        config.requireScan && !permissions.scan -> GattFailure.PermissionMissing(GattPermission.SCAN)
        !gatt.bluetoothOn -> GattFailure.BluetoothOff
        else -> null
    }

/** The client has not come up and is not closed: it is on its way to Up, or waits to try again. */
private fun waiting(state: GattState): Boolean = state != UP && state != GattState.CLOSED

private fun stepOf(state: GattState): GattStep =
    when (state) {
        GattState.CONNECTING -> GattStep.CONNECT
        GattState.DISCOVERING -> GattStep.DISCOVER
        GattState.MTU_EXCHANGE -> GattStep.MTU
        else -> GattStep.SUBSCRIBE
    }

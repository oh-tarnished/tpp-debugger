package dev.tpp.android.bluetooth.gatt

/** What a step of the handshake decides: go to a state, fail, or stay and wait. */
internal sealed interface Outcome {
    data class To(
        val state: GattState,
    ) : Outcome

    data class Fail(
        val failure: GattFailure,
    ) : Outcome

    data object Stay : Outcome
}

private const val OK = 0

/** The steps from a connection to the enabled notifications: what to ask in each state and what an event means. */
internal class Handshake(
    private val gatt: Gatt,
    private val config: GattConfig,
    private val out: GattOutputs,
) {
    /** Asks the stack for the operation of [state] (the one operation that is outstanding afterwards). */
    fun begin(state: GattState): Outcome =
        when (state) {
            GattState.DISCOVERING -> ask(gatt.discoverServices(), GattStep.DISCOVER)
            GattState.MTU_EXCHANGE -> mtuStep()
            GattState.SUBSCRIBING -> ask(gatt.enableNotifications(), GattStep.SUBSCRIBE)
            else -> Outcome.Stay
        }

    /** What [event] means in [state]. */
    fun on(
        state: GattState,
        event: CallbackEvent,
    ): Outcome =
        when (event) {
            is CallbackEvent.Connection -> connection(state, event)
            is CallbackEvent.Discovered -> if (state == GattState.DISCOVERING) discovered(event) else Outcome.Stay
            is CallbackEvent.MtuChanged -> mtu(state, event)
            is CallbackEvent.Descriptor -> descriptor(state, event)
            else -> Outcome.Stay
        }

    private fun ask(
        accepted: Boolean,
        step: GattStep,
    ): Outcome = if (accepted) Outcome.Stay else Outcome.Fail(GattFailure.Refused(step))

    /** A stack that refuses the MTU request is not a failure: the unit size stays 20 (Q102). */
    private fun mtuStep(): Outcome {
        val asked = gatt.requestMtu(config.maxUnit + ATT_OVERHEAD)
        return if (asked) Outcome.Stay else Outcome.To(GattState.SUBSCRIBING)
    }

    private fun connection(
        state: GattState,
        event: CallbackEvent.Connection,
    ): Outcome {
        val failed = GattFailure.StepFailed(GattStep.CONNECT, event.status)
        return when {
            state == GattState.CONNECTING -> {
                if (event.connected && event.status == OK) Outcome.To(GattState.DISCOVERING) else Outcome.Fail(failed)
            }

            !event.connected -> {
                Outcome.Fail(GattFailure.Disconnected(event.status))
            }

            else -> {
                Outcome.Stay
            }
        }
    }

    private fun discovered(event: CallbackEvent.Discovered): Outcome {
        val failed = GattFailure.StepFailed(GattStep.DISCOVER, event.status)
        val failure = if (event.status == OK) shapeFailure(gatt.shape()) else failed
        return if (failure == null) Outcome.To(GattState.MTU_EXCHANGE) else Outcome.Fail(failure)
    }

    /** A new MTU is published as the unit size at once; only the answer to our request ends the step (Q102). */
    private fun mtu(
        state: GattState,
        event: CallbackEvent.MtuChanged,
    ): Outcome {
        val active = state in GattState.DISCOVERING..GattState.UP
        if (event.status == OK && active) out.resize(config.unitFor(event.attMtu))
        return if (state == GattState.MTU_EXCHANGE) Outcome.To(GattState.SUBSCRIBING) else Outcome.Stay
    }

    private fun descriptor(
        state: GattState,
        event: CallbackEvent.Descriptor,
    ): Outcome {
        val failed = GattFailure.StepFailed(GattStep.SUBSCRIBE, event.status)
        return when {
            state == GattState.SUBSCRIBING && event.enabled -> {
                if (event.status == OK) Outcome.To(GattState.UP) else Outcome.Fail(failed)
            }

            state == GattState.UP && !event.enabled -> {
                Outcome.Fail(GattFailure.NotificationsDisabled)
            }

            else -> {
                Outcome.Stay
            }
        }
    }
}

/** The service and the two characteristics with the properties that the binding needs (spec 4.6), or the failure. */
internal fun shapeFailure(shape: GattShape): GattFailure? {
    val to = shape.toDeviceProperties
    val from = shape.fromDeviceProperties
    val write = GattIds.PROPERTY_WRITE_WITHOUT_RESPONSE
    val notify = GattIds.PROPERTY_NOTIFY
    return when {
        !shape.service -> GattFailure.ServiceMissing
        to == null -> GattFailure.CharacteristicMissing(GattCharacteristic.TO_DEVICE)
        from == null -> GattFailure.CharacteristicMissing(GattCharacteristic.FROM_DEVICE)
        to and write == 0 -> GattFailure.PropertyMissing(GattCharacteristic.TO_DEVICE)
        from and notify == 0 -> GattFailure.PropertyMissing(GattCharacteristic.FROM_DEVICE)
        else -> null
    }
}

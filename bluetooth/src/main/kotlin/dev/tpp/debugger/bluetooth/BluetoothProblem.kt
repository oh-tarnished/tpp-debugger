package dev.tpp.debugger.bluetooth

import dev.tpp.android.bluetooth.gatt.GattFailure
import dev.tpp.android.bluetooth.gatt.GattStep
import dev.tpp.debugger.engine.session.ConnectProblem
import dev.tpp.debugger.engine.session.ProblemKind

/** What [failure] of the Bluetooth driver means for a person. */
internal fun problemOf(failure: GattFailure?): ConnectProblem =
    when (failure) {
        is GattFailure.NotUpInTime -> {
            val last = problemOf(failure.last)
            ConnectProblem("Not connected after ${failure.limitMs / 1000} seconds. ${last.message}", last.kind, last.status)
        }
        is GattFailure.StaleBond ->
            ConnectProblem("The phone still has an old key (status ${failure.status}).", ProblemKind.OLD_PAIRING, failure.status)
        is GattFailure.Pairing ->
            ConnectProblem("The phone was still pairing. Finish the pairing, then connect again.", ProblemKind.PAIRING)
        is GattFailure.PermissionMissing ->
            ConnectProblem("The app may not use Bluetooth. Allow Nearby devices for it.", ProblemKind.PERMISSION)
        GattFailure.BluetoothOff -> ConnectProblem("Bluetooth is off.", ProblemKind.OTHER)
        is GattFailure.TimedOut -> ConnectProblem("The device did not answer while ${doing(failure.step)}.", ProblemKind.OTHER)
        is GattFailure.Refused -> ConnectProblem("The phone refused ${doing(failure.step)}.", ProblemKind.OTHER)
        is GattFailure.StepFailed ->
            ConnectProblem("It failed while ${doing(failure.step)} (status ${failure.status}).", ProblemKind.OTHER, failure.status)
        is GattFailure.Disconnected ->
            ConnectProblem("The connection was lost (status ${failure.status}).", ProblemKind.OTHER, failure.status)
        GattFailure.ServiceMissing, is GattFailure.CharacteristicMissing, is GattFailure.PropertyMissing ->
            ConnectProblem("This device does not speak Link.", ProblemKind.OTHER)
        GattFailure.NotificationsDisabled -> ConnectProblem("The device stopped sending.", ProblemKind.OTHER)
        GattFailure.ServiceChanged -> ConnectProblem("The device changed its services.", ProblemKind.OTHER)
        is GattFailure.UnitTooLarge -> ConnectProblem("A packet of ${failure.size} bytes is too large.", ProblemKind.OTHER)
        null -> ConnectProblem("The device did not answer.", ProblemKind.OTHER)
    }

private fun doing(step: GattStep): String =
    when (step) {
        GattStep.CONNECT -> "connecting"
        GattStep.DISCOVER -> "reading its services"
        GattStep.MTU -> "agreeing on the packet size"
        GattStep.SUBSCRIBE -> "turning on its messages"
        GattStep.WRITE -> "sending"
    }

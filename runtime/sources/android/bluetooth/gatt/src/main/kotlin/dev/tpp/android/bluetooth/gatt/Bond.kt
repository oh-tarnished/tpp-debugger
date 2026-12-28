package dev.tpp.android.bluetooth.gatt

import dev.tpp.android.bluetooth.gatt.GattFailure.Disconnected
import dev.tpp.android.bluetooth.gatt.GattFailure.StepFailed
import dev.tpp.android.bluetooth.gatt.GattFailure.TimedOut

private const val STRIKES = 2

/** The bond of the phone with the device, as the stack says (BluetoothDevice.getBondState). */
public enum class GattBond {
    /** The phone holds no bond with the device (BOND_NONE). */
    NONE,

    /** The phone is pairing with the device now (BOND_BONDING). */
    BONDING,

    /** The phone holds a bond with the device (BOND_BONDED). */
    BONDED,
}

/**
 * The numbers of the stack that point to the security of the link. The first three are the constants of
 * BluetoothGatt, checked against the SDK by a test; the other three are not in the SDK: 133 is the catch-all error
 * of the Android stack (GATT_ERROR, 0x85), and 0x13 and 0x3D are reasons of the HCI that arrive as the status of a
 * lost connection.
 */
public object GattCodes {
    /** BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION. */
    public const val INSUFFICIENT_AUTHENTICATION: Int = 5

    /** BluetoothGatt.GATT_INSUFFICIENT_AUTHORIZATION. */
    public const val INSUFFICIENT_AUTHORIZATION: Int = 8

    /** BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION. */
    public const val INSUFFICIENT_ENCRYPTION: Int = 15

    /** GATT_ERROR of the Android stack (0x85). */
    public const val ERROR: Int = 133

    /** HCI reason 0x13, remote user terminated the connection: what a peripheral sends when it drops a link. */
    public const val HCI_REMOTE_USER_TERMINATED: Int = 0x13

    /** HCI reason 0x3D, connection terminated due to a MIC failure: the keys of the two sides differ. */
    public const val HCI_MIC_FAILURE: Int = 0x3D
}

private val STEP_CODES =
    setOf(
        GattCodes.INSUFFICIENT_AUTHENTICATION,
        GattCodes.INSUFFICIENT_AUTHORIZATION,
        GattCodes.INSUFFICIENT_ENCRYPTION,
        GattCodes.ERROR,
    )
private val DROP_CODES = STEP_CODES + setOf(GattCodes.HCI_REMOTE_USER_TERMINATED, GattCodes.HCI_MIC_FAILURE)

/**
 * Names the cause of a failure on the way to Up when the bond of the phone explains it. The bond is read once, at the
 * failure: BONDING is [GattFailure.Pairing] and counts for nothing else; BONDED with a status of [STEP_CODES] (a step
 * failed) or [DROP_CODES] (the link dropped) twice in a row, with no Up between, is [GattFailure.StaleBond]. One retry
 * is allowed because 133 is also the transient error of the stack after a disconnect; two in a row on a bonded device
 * are the same cause every time, and each further attempt only makes the peripheral run another pairing. Nothing here
 * removes a bond.
 */
internal class BondWatch(
    private val gatt: Gatt,
) {
    private var strikes = 0

    /** The failure to report for [failure], which ended [step] (null: the client was not on its way to Up). */
    fun name(
        failure: GattFailure,
        step: GattStep?,
    ): GattFailure {
        val of = failure is StepFailed || failure is TimedOut || failure is Disconnected
        val bond = if (step != null && of) gatt.bond else GattBond.NONE
        val status = if (bond == GattBond.BONDED) suspect(failure) else null
        strikes = if (status == null) 0 else strikes + 1
        return when {
            step == null || !of -> failure
            bond == GattBond.BONDING -> GattFailure.Pairing(step)
            status != null && strikes >= STRIKES -> GattFailure.StaleBond(step, status)
            else -> failure
        }
    }

    /** The client is up: the count starts again. */
    fun reset() {
        strikes = 0
    }

    /** The status that the bond may explain: a link that dropped may carry an HCI reason, a step may not. */
    private fun suspect(failure: GattFailure): Int? {
        val dropped = failure is Disconnected || (failure is StepFailed && failure.step == GattStep.CONNECT)
        val codes = if (dropped) DROP_CODES else STEP_CODES
        val status =
            when (failure) {
                is StepFailed -> failure.status
                is Disconnected -> failure.status
                else -> null
            }
        return status?.takeIf { it in codes }
    }
}

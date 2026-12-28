package dev.tpp.debugger.usb

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import dev.tpp.debugger.engine.serial.CdcPort
import dev.tpp.debugger.engine.serial.SerialPort
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.ConnectProblem
import dev.tpp.debugger.engine.session.ProblemKind
import dev.tpp.debugger.engine.session.Target
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException

private const val ANSWER = "dev.tpp.debugger.usb.ANSWER"

/** Something on the USB cable. [usable] is whether it is a serial port that the app has a driver for. */
class UsbBoard(
    val target: Target,
    val usable: Boolean,
)

/** Finds the boards on the USB cable and opens their serial ports. */
class UsbBoards(
    context: Context,
) {
    private val context: Context = context.applicationContext
    private val manager: UsbManager? = context.getSystemService(UsbManager::class.java)

    /** What is plugged in, again with every change. */
    val boards: Flow<List<UsbBoard>> =
        hears(UsbManager.ACTION_USB_DEVICE_ATTACHED, UsbManager.ACTION_USB_DEVICE_DETACHED) { now() }.conflate()

    /** What is plugged in now. */
    fun now(): List<UsbBoard> = devices().map { (id, device) -> UsbBoard(Target(id, nameOf(device), Carrier.USB), UsbParts.of(device) != null) }

    /** The devices by a name that stays the same when a board is plugged in again. Two boards of one kind are told apart by their order. */
    private fun devices(): Map<String, UsbDevice> {
        val found = LinkedHashMap<String, UsbDevice>()
        for (device in manager?.deviceList?.values.orEmpty().sortedBy { it.deviceName }) {
            val kind = "usb:%04x:%04x".format(device.vendorId, device.productId)
            found[generateSequence(1) { it + 1 }.map { if (it == 1) kind else "$kind:$it" }.first { it !in found }] = device
        }
        return found
    }

    private fun nameOf(device: UsbDevice): String = device.productName?.trim()?.ifEmpty { null } ?: "USB %04x:%04x".format(device.vendorId, device.productId)

    /** Opens the serial port of [target], after Android has asked the person. Throws a [ConnectProblem] when that does not work. */
    suspend fun open(target: Target): SerialPort {
        val device = devices()[target.id] ?: fail("The board is not on the cable. Plug it in and connect again.", ProblemKind.CABLE)
        val parts = UsbParts.of(device) ?: fail("The app has no driver for this USB device.", ProblemKind.OTHER)
        val usb = checkNotNull(manager)
        if (!allowed(usb, device)) fail("Android does not let the app use the board until you allow it.", ProblemKind.PERMISSION)
        return withContext(Dispatchers.IO) {
            try {
                val connection = usb.openDevice(device) ?: throw IOException("Android gives no reason")
                CdcPort(AndroidPipe(connection, parts) { device.deviceName in usb.deviceList })
            } catch (refused: IOException) {
                fail("The board cannot be opened: ${refused.message}.", ProblemKind.OTHER, refused)
            } catch (refused: SecurityException) {
                fail("Android does not let the app use the board until you allow it.", ProblemKind.PERMISSION, refused)
            }
        }
    }

    private suspend fun allowed(
        usb: UsbManager,
        device: UsbDevice,
    ): Boolean {
        if (usb.hasPermission(device)) return true
        // Android puts its answer into the intent, so it must be able to change it. Only this app gets it.
        val answer = PendingIntent.getBroadcast(context, 0, Intent(ANSWER).setPackage(context.packageName), PendingIntent.FLAG_MUTABLE)
        var asked = false
        hears(ANSWER) {
            val first = !asked
            if (first) {
                asked = true
                usb.requestPermission(device, answer)
            }
            first
        }.first { waiting -> !waiting }
        return usb.hasPermission(device)
    }

    private fun fail(
        words: String,
        kind: ProblemKind,
        cause: Throwable? = null,
    ): Nothing = throw ConnectProblem(words, kind, cause = cause)

    /** Gives [look] at once, and again each time that Android says one of [actions]. */
    @SuppressLint("UnspecifiedRegisterReceiverFlag") // the flag exists from Android 13 on, and it is given there
    private fun <T> hears(
        vararg actions: String,
        look: () -> T,
    ): Flow<T> =
        callbackFlow {
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) {
                        trySend(look())
                    }
                }
            val filter = IntentFilter().apply { actions.forEach(::addAction) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            trySend(look())
            awaitClose { context.unregisterReceiver(receiver) }
        }
}

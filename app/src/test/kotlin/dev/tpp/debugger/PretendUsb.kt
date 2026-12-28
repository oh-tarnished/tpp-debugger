package dev.tpp.debugger

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import android.os.Parcelable
import androidx.test.core.app.ApplicationProvider
import dev.tpp.debugger.engine.serial.SerialPort
import org.robolectric.Shadows
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

internal const val PACKET = 64
private const val WAIT_MS = 100L

/** The USB socket of a phone that is not there. The shadows in PretendAndroid.kt stand for the part of Android that talks to the cable. */
object PretendUsb {
    internal val toBoard = LinkedBlockingQueue<ByteArray>()
    internal val toPhone = LinkedBlockingQueue<ByteArray>()
    internal val waiting = LinkedBlockingQueue<UsbRequest>()

    /** The class requests that arrived at the board: type, number, value and interface. */
    val requests = LinkedBlockingQueue<List<Int>>()

    @Volatile internal var plugged = false

    /** What the person answers when Android asks; null when it must not ask. */
    @Volatile var answer: Boolean? = null

    private val manager get() = ApplicationProvider.getApplicationContext<Context>().getSystemService(UsbManager::class.java)

    /** Plugs [device] in. */
    fun plug(
        device: UsbDevice,
        allowed: Boolean,
    ) {
        listOf(toBoard, toPhone, waiting, requests).forEach { it.clear() }
        plugged = true
        Shadows.shadowOf(manager).addOrUpdateUsbDevice(device, allowed)
        tell(UsbManager.ACTION_USB_DEVICE_ATTACHED)
    }

    /** Pulls the cable of [device]. */
    fun pull(device: UsbDevice) {
        plugged = false
        Shadows.shadowOf(manager).removeUsbDevice(device)
        tell(UsbManager.ACTION_USB_DEVICE_DETACHED)
    }

    private fun tell(action: String) = ApplicationProvider.getApplicationContext<Context>().sendBroadcast(Intent(action))

    /** The end of the line in the board. */
    val board =
        object : SerialPort {
            override fun read(): ByteArray = toBoard.poll(WAIT_MS, TimeUnit.MILLISECONDS) ?: ByteArray(0)

            override fun write(bytes: ByteArray): Unit = bytes.toList().chunked(PACKET).forEach { toPhone.add(it.toByteArray()) }

            override fun close() = Unit
        }

    /** A board as an ESP32-S3 shows itself on its own socket: a serial port and a debug probe. */
    fun esp32(): UsbDevice =
        device("USB JTAG/serial debug unit", 0x303A, 0x1001, face(0, 2, 2, 0x82 to 3), face(1, 10, 0, 0x01 to 2, 0x81 to 2), face(2, 255, 255, 0x02 to 2, 0x83 to 2))

    /** A cable with a chip that has its own way to talk, so the app has no driver for it. */
    fun strange(): UsbDevice = device("CP2102 USB to UART", 0x10C4, 0xEA60, face(0, 255, 0, 0x01 to 2, 0x82 to 2))

    private fun face(
        id: Int,
        kind: Int,
        below: Int,
        vararg ends: Pair<Int, Int>,
    ): UsbInterface =
        make<UsbInterface>(id, 0, null, kind, below, 0).also { face ->
            val all: Array<Parcelable> = ends.map { (address, way) -> make<UsbEndpoint>(address, way, PACKET, 0) }.toTypedArray()
            ReflectionHelpers.callInstanceMethod<Unit>(face, "setEndpoints", ReflectionHelpers.ClassParameter.from(Array<Parcelable>::class.java, all))
        }

    private fun device(
        name: String,
        vendor: Int,
        product: Int,
        vararg faces: UsbInterface,
    ): UsbDevice {
        val all: Array<Parcelable> = arrayOf(*faces)
        val setup = make<UsbConfiguration>(1, null, 0, 250)
        ReflectionHelpers.callInstanceMethod<Unit>(setup, "setInterfaces", ReflectionHelpers.ClassParameter.from(Array<Parcelable>::class.java, all))
        val builder = Class.forName("android.hardware.usb.UsbDevice\$Builder").constructors.first { it.parameterCount == 16 }
        val made = builder.newInstance("/dev/bus/usb/001/$product", vendor, product, 239, 2, 1, "a maker", name, "1.0", arrayOf(setup), null, false, false, false, false, false)
        val build = made.javaClass.methods.first { it.name == "build" }
        return build.invoke(made, ReflectionHelpers.createNullProxy(build.parameterTypes.single())) as UsbDevice
    }

    // The constructors are hidden from apps, but they are there.
    private inline fun <reified T> make(vararg values: Any?): T = T::class.java.constructors.first { it.parameterCount == values.size }.newInstance(*values) as T
}

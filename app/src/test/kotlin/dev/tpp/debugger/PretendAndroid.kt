package dev.tpp.debugger

import android.app.PendingIntent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import org.robolectric.Shadows
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowUsbManager
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Lets the person answer when the app asks for a board. */
@Implements(UsbManager::class)
class PretendUsbManager : ShadowUsbManager() {
    @RealObject private lateinit var real: UsbManager

    /** Asks the person. */
    @Implementation
    fun requestPermission(
        device: UsbDevice,
        intent: PendingIntent,
    ) {
        if (checkNotNull(PretendUsb.answer) { "the app must not ask" }) Shadows.shadowOf(real).addOrUpdateUsbDevice(device, true)
        intent.send()
    }
}

/** A read that waits for bytes of the board. */
@Implements(UsbRequest::class)
class PretendRequest {
    @RealObject private lateinit var real: UsbRequest

    /** Where the bytes go. */
    var buffer: ByteBuffer? = null

    /** Belongs to a connection. */
    @Implementation
    fun initialize(
        connection: UsbDeviceConnection,
        endpoint: UsbEndpoint,
    ): Boolean = endpoint.address == 0x81

    /** Waits from now on. */
    @Implementation
    fun queue(into: ByteBuffer): Boolean {
        buffer = into
        return PretendUsb.plugged && PretendUsb.waiting.add(real)
    }

    /** Waits no more. */
    @Implementation
    fun cancel(): Boolean = PretendUsb.waiting.remove(real)

    /** Ends. */
    @Implementation
    fun close() = Unit
}

/** The connection to the board. */
@Implements(UsbDeviceConnection::class)
class PretendConnection {
    /** Takes an interface. */
    @Implementation
    fun claimInterface(
        face: UsbInterface,
        force: Boolean,
    ): Boolean = force

    /** Gives it back. */
    @Implementation
    fun releaseInterface(face: UsbInterface): Boolean = true

    /** Ends. */
    @Implementation
    fun close() = Unit

    /** Settings of the line. */
    @Implementation
    fun controlTransfer(
        type: Int,
        request: Int,
        value: Int,
        index: Int,
        data: ByteArray?,
        length: Int,
        timeout: Int,
    ): Int {
        PretendUsb.requests.add(listOf(type, request, value, index))
        return length
    }

    /** Bytes for the board. */
    @Implementation
    fun bulkTransfer(
        endpoint: UsbEndpoint,
        data: ByteArray,
        offset: Int,
        length: Int,
        timeout: Int,
    ): Int {
        if (!PretendUsb.plugged || endpoint.address != 0x01) return -1
        // Less than asked, as a real cable may do.
        val count = minOf(length, PACKET)
        PretendUsb.toBoard.add(data.copyOfRange(offset, offset + count))
        return count
    }

    /** The next read that has ended. After the cable is pulled, all of them end with nothing. */
    @Implementation
    fun requestWait(timeout: Long): UsbRequest {
        val bytes = PretendUsb.toPhone.poll(timeout, TimeUnit.MILLISECONDS)
        if (bytes == null && PretendUsb.plugged) throw TimeoutException()
        val done = PretendUsb.waiting.poll() ?: throw IOException("no read is waiting")
        val shadow = org.robolectric.shadow.api.Shadow.extract<PretendRequest>(done)
        bytes?.let { checkNotNull(shadow.buffer).put(it) }
        return done
    }
}

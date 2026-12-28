package dev.tpp.debugger.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbRequest
import dev.tpp.debugger.engine.serial.UsbPipe
import java.io.IOException
import java.nio.BufferOverflowException
import java.nio.ByteBuffer
import java.util.concurrent.TimeoutException

/** How many reads wait at the same time, so that the board never has to. */
private const val READS = 8
private const val READ_MS = 100L
private const val WRITE_MS = 1000
private const val TO_INTERFACE = UsbConstants.USB_TYPE_CLASS or 1

/** The endpoints of a board through Android's USB host API. [isThere] is asked whether the board is still plugged in. */
internal class AndroidPipe(
    private val connection: UsbDeviceConnection,
    private val parts: UsbParts,
    private val isThere: () -> Boolean,
) : UsbPipe {
    private val reads: List<UsbRequest>

    init {
        if (!connection.claimInterface(parts.control, true) || !connection.claimInterface(parts.data, true)) {
            connection.close()
            throw IOException("another program uses the board")
        }
        reads =
            List(READS) {
                // One packet for each read: a longer one would wait until it is full.
                UsbRequest().apply {
                    initialize(connection, parts.input)
                    clientData = ByteBuffer.allocate(parts.input.maxPacketSize)
                }
            }
        if (!reads.all(::ask)) {
            close()
            throw IOException("the board cannot be read")
        }
    }

    private fun ask(read: UsbRequest): Boolean = read.queue((read.clientData as ByteBuffer).also { it.clear() })

    override fun control(
        request: Int,
        value: Int,
        data: ByteArray,
    ): Boolean = connection.controlTransfer(TO_INTERFACE, request, value, parts.control.id, data, data.size, WRITE_MS) >= 0

    override fun read(): ByteArray {
        val done =
            try {
                connection.requestWait(READ_MS)
            } catch (nothing: TimeoutException) {
                if (isThere()) return ByteArray(0)
                throw IOException("the board is not plugged in", nothing)
            } catch (broken: BufferOverflowException) {
                throw IOException("the board sent too much", broken)
            }
        val buffer = done?.clientData as? ByteBuffer ?: throw IOException("the board is gone")
        buffer.flip()
        val bytes = ByteArray(buffer.remaining()).also(buffer::get)
        if (!ask(done)) throw IOException("the board is gone")
        return bytes
    }

    override fun write(bytes: ByteArray) {
        var at = 0
        while (at < bytes.size) {
            val count = connection.bulkTransfer(parts.output, bytes, at, bytes.size - at, WRITE_MS)
            if (count <= 0) throw IOException("the board does not take the bytes")
            at += count
        }
    }

    override fun close() {
        reads.forEach {
            it.cancel()
            it.close()
        }
        connection.releaseInterface(parts.data)
        connection.releaseInterface(parts.control)
        connection.close()
    }
}

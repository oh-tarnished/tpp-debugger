package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.serial.SerialPort
import dev.tpp.debugger.engine.serial.UsbPipe
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.random.Random

private const val PACKET = 64
private const val WAIT_MS = 100L

/** A USB cable that is not there: what one end writes arrives at the other one in packets of any size up to 64 bytes. */
class FakeCable {
    private val toBoard = LinkedBlockingQueue<ByteArray>()
    private val toPhone = LinkedBlockingQueue<ByteArray>()

    /** Whether it is plugged in. */
    @Volatile
    var plugged = true

    /** The share of the bytes that arrive changed, from 0 to 1. */
    @Volatile
    var noise = 0.0

    /** The class requests that the phone sent: the number, the value and the data. */
    val requests = ArrayList<Triple<Int, Int, List<Byte>>>()

    /** Whether the phone let the device go. */
    @Volatile
    var released = false

    private fun put(
        line: LinkedBlockingQueue<ByteArray>,
        bytes: ByteArray,
    ) {
        if (!plugged) throw IOException("no such device")
        val changed = ByteArray(bytes.size) { if (Random.nextDouble() < noise) Random.nextInt().toByte() else bytes[it] }
        var at = 0
        while (at < changed.size) {
            val until = minOf(changed.size, at + Random.nextInt(1, PACKET + 1))
            line.add(changed.copyOfRange(at, until))
            at = until
        }
    }

    private fun take(line: LinkedBlockingQueue<ByteArray>): ByteArray {
        if (!plugged) throw IOException("no such device")
        return line.poll(WAIT_MS, TimeUnit.MILLISECONDS) ?: ByteArray(0)
    }

    /** What the board prints on the same line, as a console does. */
    fun prints(text: String): Unit = put(toPhone, text.encodeToByteArray())

    /** The end in the phone. */
    val phone =
        object : UsbPipe {
            override fun control(
                request: Int,
                value: Int,
                data: ByteArray,
            ): Boolean {
                requests.add(Triple(request, value, data.toList()))
                return true
            }

            override fun read(): ByteArray = take(toPhone)

            override fun write(bytes: ByteArray): Unit = put(toBoard, bytes)

            override fun close() {
                released = true
            }
        }

    /** The end in the board. */
    val board =
        object : SerialPort {
            override fun read(): ByteArray = take(toBoard)

            override fun write(bytes: ByteArray): Unit = put(toPhone, bytes)

            override fun close() = Unit
        }
}

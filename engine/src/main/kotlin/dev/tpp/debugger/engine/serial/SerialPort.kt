package dev.tpp.debugger.engine.serial

import java.io.IOException

/** A serial line to a board that is open. One thread reads and another one writes. */
interface SerialPort {
    /** What has arrived, or no bytes when nothing did for a tenth of a second or so. Throws [IOException] when the board is gone. */
    fun read(): ByteArray

    /** Hands [bytes] over. Throws [IOException] when that did not work; a part may be on its way then. */
    fun write(bytes: ByteArray)

    /** Lets the line go. */
    fun close()
}

/** The endpoints of a USB device that acts as a serial port, as the system gives them. */
interface UsbPipe {
    /** Sends the class [request] with [value] and [data] to the interface that controls the port; false when the device refuses it. */
    fun control(
        request: Int,
        value: Int,
        data: ByteArray = ByteArray(0),
    ): Boolean

    /** As [SerialPort.read]. */
    fun read(): ByteArray

    /** As [SerialPort.write]. */
    fun write(bytes: ByteArray)

    /** As [SerialPort.close]. */
    fun close()
}

private const val SET_LINE_CODING = 0x20
private const val SET_CONTROL_LINE_STATE = 0x22
private const val READY_BITS = 3
private const val DATA_BITS = 8
private const val BAUD = 115_200
private const val BYTE_BITS = 8

/**
 * A serial port of the USB class for them (CDC ACM), over [pipe]. Making it sets 115200 baud, 8 data bits, no parity and one
 * stop bit, and says that a terminal is there. A board with its own USB socket does not care about the speed.
 */
class CdcPort(
    private val pipe: UsbPipe,
) : SerialPort {
    init {
        val speed = ByteArray(Int.SIZE_BYTES) { (BAUD shr (BYTE_BITS * it)).toByte() }
        // Some boards refuse these, because nothing is behind them; the line works all the same.
        pipe.control(SET_LINE_CODING, 0, speed + byteArrayOf(0, 0, DATA_BITS.toByte()))
        // Both lines at once: with only one of them, some boards restart.
        pipe.control(SET_CONTROL_LINE_STATE, READY_BITS)
    }

    override fun read(): ByteArray = pipe.read()

    override fun write(bytes: ByteArray): Unit = pipe.write(bytes)

    override fun close() {
        pipe.control(SET_CONTROL_LINE_STATE, 0)
        pipe.close()
    }
}

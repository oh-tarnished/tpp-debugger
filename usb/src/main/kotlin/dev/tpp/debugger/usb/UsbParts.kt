package dev.tpp.debugger.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface

private const val SUBCLASS_ACM = 2

/** The parts of a USB device that make a serial port of the USB class for them (CDC ACM). */
internal class UsbParts(
    /** Takes the settings of the line. */
    val control: UsbInterface,
    /** Carries the bytes. */
    val data: UsbInterface,
    /** From the board. */
    val input: UsbEndpoint,
    /** To the board. */
    val output: UsbEndpoint,
) {
    companion object {
        /** The first serial port of [device], or null when it has none of this class. */
        fun of(device: UsbDevice): UsbParts? {
            val all = List(device.interfaceCount, device::getInterface)
            val control = all.firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_COMM && it.interfaceSubclass == SUBCLASS_ACM } ?: return null
            return all
                .filter { it.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA && it.id > control.id }
                .sortedBy { it.id }
                .firstNotNullOfOrNull { data ->
                    val input = bulk(data, UsbConstants.USB_DIR_IN)
                    val output = bulk(data, UsbConstants.USB_DIR_OUT)
                    if (input == null || output == null) null else UsbParts(control, data, input, output)
                }
        }

        private fun bulk(
            data: UsbInterface,
            direction: Int,
        ): UsbEndpoint? = List(data.endpointCount, data::getEndpoint).firstOrNull { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == direction }
    }
}

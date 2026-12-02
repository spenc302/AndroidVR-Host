package com.androidvrhost.transport

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager

/**
 * Phone-host USB probe. The RedMagic remains the USB host; the Quest is
 * expected to enumerate as a downstream USB peripheral through the adapter.
 *
 * This inspects descriptors only. A real bulk-data session requires the
 * Quest-side app/firmware to expose a compatible USB gadget interface.
 */
object UsbDiagnostics {
    fun describeAttachedDevices(context: Context): String {
        val manager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        val devices = manager.deviceList.values
        if (devices.isEmpty()) {
            return "No USB peripherals visible to the phone. Check the cable, hub power, " +
                "USB-C role negotiation and Quest USB prompt."
        }

        return devices.joinToString(separator = "\n\n") { device ->
            val interfaces = (0 until device.interfaceCount).map { index ->
                val usbInterface = device.getInterface(index)
                val endpoints = (0 until usbInterface.endpointCount).map { endpointIndex ->
                    val endpoint = usbInterface.getEndpoint(endpointIndex)
                    val direction = if (endpoint.direction == UsbConstants.USB_DIR_IN) "IN" else "OUT"
                    val type = when (endpoint.type) {
                        UsbConstants.USB_ENDPOINT_XFER_BULK -> "bulk"
                        UsbConstants.USB_ENDPOINT_XFER_INT -> "interrupt"
                        UsbConstants.USB_ENDPOINT_XFER_ISOC -> "isochronous"
                        else -> "control"
                    }
                    "$direction/$type maxPacket=${endpoint.maxPacketSize}"
                }.joinToString()
                "  Interface $index: class=${usbInterface.interfaceClass}, " +
                    "subclass=${usbInterface.interfaceSubclass}, protocol=${usbInterface.interfaceProtocol}; " +
                    "endpoints=[$endpoints]"
            }
            "USB peripheral: ${device.deviceName}\n" +
                "VID=${device.vendorId} PID=${device.productId}\n" +
                "Interfaces:\n" + interfaces.joinToString("\n")
        }
    }
}

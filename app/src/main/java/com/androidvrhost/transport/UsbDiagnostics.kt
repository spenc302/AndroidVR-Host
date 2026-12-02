package com.androidvrhost.transport

import android.content.Context
import android.hardware.usb.UsbManager

/**
 * USB v0.2 discovery probe. Enumerates attached USB devices only; this does not
 * imply that a usable network or data tunnel to Quest has been established.
 */
object UsbDiagnostics {
    fun describeAttachedDevices(context: Context): String {
        val manager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        val devices = manager.deviceList.values
        if (devices.isEmpty()) return "No USB peripherals currently visible to Android."
        return devices.joinToString(separator = "\n") { device ->
            "USB device: ${device.deviceName} · VID ${device.vendorId} · PID ${device.productId}"
        }
    }
}

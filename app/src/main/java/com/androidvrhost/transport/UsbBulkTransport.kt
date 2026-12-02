package com.androidvrhost.transport

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.Closeable

/**
 * Generic phone-host USB bulk link.
 *
 * The caller must first obtain USB permission and select a Quest-compatible
 * interface containing one bulk IN and one bulk OUT endpoint. USB bulk is
 * bidirectional; IN/OUT are named from the phone host's point of view.
 */
class UsbBulkTransport private constructor(
    private val connection: UsbDeviceConnection,
    private val usbInterface: UsbInterface,
    private val inputEndpoint: android.hardware.usb.UsbEndpoint,
    private val outputEndpoint: android.hardware.usb.UsbEndpoint
) : Closeable {

    @Volatile private var closed = false

    @Synchronized
    fun write(packet: ByteArray, timeoutMs: Int = DEFAULT_TIMEOUT_MS): Int {
        check(!closed) { "USB transport is closed" }
        return connection.bulkTransfer(outputEndpoint, packet, packet.size, timeoutMs)
    }

    @Synchronized
    fun read(buffer: ByteArray, timeoutMs: Int = DEFAULT_TIMEOUT_MS): Int {
        check(!closed) { "USB transport is closed" }
        return connection.bulkTransfer(inputEndpoint, buffer, buffer.size, timeoutMs)
    }

    override fun close() {
        if (closed) return
        closed = true
        try { connection.releaseInterface(usbInterface) } catch (_: Exception) {}
        connection.close()
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 1000

        /**
         * Returns null if permission is missing, the interface is unsuitable,
         * or the device cannot be opened/claimed.
         */
        fun open(
            manager: UsbManager,
            device: UsbDevice,
            interfaceIndex: Int
        ): UsbBulkTransport? {
            if (!manager.hasPermission(device)) return null
            if (interfaceIndex !in 0 until device.interfaceCount) return null

            val usbInterface = device.getInterface(interfaceIndex)
            var input: android.hardware.usb.UsbEndpoint? = null
            var output: android.hardware.usb.UsbEndpoint? = null

            for (index in 0 until usbInterface.endpointCount) {
                val endpoint = usbInterface.getEndpoint(index)
                if (endpoint.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                if (endpoint.direction == UsbConstants.USB_DIR_IN && input == null) input = endpoint
                if (endpoint.direction == UsbConstants.USB_DIR_OUT && output == null) output = endpoint
            }
            val inEndpoint = input ?: return null
            val outEndpoint = output ?: return null
            val connection = manager.openDevice(device) ?: return null
            if (!connection.claimInterface(usbInterface, true)) {
                connection.close()
                return null
            }
            return UsbBulkTransport(connection, usbInterface, inEndpoint, outEndpoint)
        }
    }
}

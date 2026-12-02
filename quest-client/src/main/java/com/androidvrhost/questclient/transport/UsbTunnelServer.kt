package com.androidvrhost.questclient.transport

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket

/** ADB-forwarded, bidirectional tunnel. Phone->Quest video; Quest->phone tracking. */
class UsbTunnelServer(
    private val port: Int = DEFAULT_PORT,
    private val onVideoPacket: (ByteArray) -> Unit,
    private val onTracking: (String) -> Unit,
    private val onStatus: (String) -> Unit
) {
    @Volatile private var running = false
    @Volatile private var client: Socket? = null
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var output: DataOutputStream? = null
    private var worker: Thread? = null
    private val writeLock = Any()

    fun start() {
        if (running) return
        running = true
        worker = Thread({
            try {
                ServerSocket(port).use { listener ->
                    serverSocket = listener
                    onStatus("USB tunnel endpoint listening on Quest TCP $port")
                    while (running) {
                        val accepted = listener.accept()
                        accepted.tcpNoDelay = true
                        accepted.keepAlive = true
                        client = accepted
                        val stream = DataOutputStream(BufferedOutputStream(accepted.getOutputStream()))
                        output = stream
                        writeChannel(CHANNEL_READY, "ANDROIDVR_USB_READY".toByteArray(Charsets.UTF_8))
                        onStatus("ADB USB tunnel connected")
                        try {
                            val input = DataInputStream(BufferedInputStream(accepted.getInputStream()))
                            while (running && !accepted.isClosed) {
                                val magic = input.readInt()
                                require(magic == MAGIC) { "Invalid USB tunnel frame magic" }
                                val version = input.readUnsignedByte()
                                require(version == VERSION) { "Unsupported USB tunnel version: $version" }
                                val channel = input.readUnsignedByte()
                                input.readUnsignedShort()
                                val length = input.readInt()
                                require(length in 0..MAX_PACKET_BYTES) { "Invalid USB tunnel packet length: $length" }
                                val payload = ByteArray(length)
                                input.readFully(payload)
                                when (channel) {
                                    CHANNEL_VIDEO -> onVideoPacket(payload)
                                    CHANNEL_TRACKING -> onTracking(payload.toString(Charsets.UTF_8))
                                    else -> throw IllegalArgumentException("Unknown USB tunnel channel: $channel")
                                }
                            }
                        } catch (error: Exception) {
                            if (running) onStatus("USB tunnel ended: " + (error.message ?: "connection closed"))
                        } finally {
                            try { accepted.close() } catch (_: Exception) {}
                            if (client === accepted) client = null
                            if (output === stream) output = null
                        }
                    }
                }
            } catch (error: Exception) {
                if (running) onStatus("USB tunnel server error: " + (error.message ?: "unknown"))
            } finally {
                running = false
                serverSocket = null
            }
        }, "AndroidVR-Quest-USB-Tunnel").apply { isDaemon = true; start() }
    }

    fun sendTracking(json: String): Boolean =
        writeChannel(CHANNEL_TRACKING, json.toByteArray(Charsets.UTF_8))

    private fun writeChannel(channel: Int, payload: ByteArray): Boolean {
        if (payload.size > MAX_PACKET_BYTES) return false
        val stream = output ?: return false
        return synchronized(writeLock) {
            try {
                stream.writeInt(MAGIC)
                stream.writeByte(VERSION)
                stream.writeByte(channel)
                stream.writeShort(0)
                stream.writeInt(payload.size)
                stream.write(payload)
                stream.flush()
                true
            } catch (_: Exception) {
                try { client?.close() } catch (_: Exception) {}
                false
            }
        }
    }

    fun stop() {
        running = false
        try { client?.close() } catch (_: Exception) {}
        try { serverSocket?.close() } catch (_: Exception) {}
        worker?.interrupt()
        worker = null
    }

    companion object {
        const val DEFAULT_PORT = 47877
        private const val MAGIC = 0x41565554 // AVUT
        private const val VERSION = 1
        private const val CHANNEL_READY = 1
        private const val CHANNEL_VIDEO = 2
        private const val CHANNEL_TRACKING = 3
        private const val MAX_PACKET_BYTES = 8 * 1024 * 1024
    }
}

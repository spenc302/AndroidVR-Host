package com.androidvrhost.media

import android.os.SystemClock
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Full-duplex media/tracking link carried over one ADB-forwarded TCP stream. */
class UsbTunnelClient(
    private val onTracking: (String) -> Unit,
    private val onControl: (String) -> Unit = {},
    private val onStatus: (String) -> Unit
) {
    @Volatile private var socket: Socket? = null
    @Volatile private var output: DataOutputStream? = null
    @Volatile private var running = false
    private var reader: Thread? = null
    private var writer: Thread? = null
    private var clockSync: Thread? = null
    private val writeLock = Any()
    private val sequence = AtomicLong(0)
    private data class OutboundPacket(val channel: Int, val bytes: ByteArray, val priority: Boolean)
    private val outgoing = ArrayBlockingQueue<OutboundPacket>(8)

    fun connect(host: String = "127.0.0.1", port: Int = DEFAULT_PORT) {
        check(socket == null) { "USB tunnel is already connected" }
        val connection = Socket()
        socket = connection
        connection.tcpNoDelay = true
        connection.keepAlive = true
        val input: DataInputStream
        try {
            connection.connect(InetSocketAddress(host, port), 5_000)
            input = DataInputStream(BufferedInputStream(connection.getInputStream()))
        } catch (error: Exception) {
            try { connection.close() } catch (_: Exception) {}
            if (socket === connection) socket = null
            throw error
        }
        try {
            val magic = input.readInt()
            require(magic == TUNNEL_MAGIC) { "Quest USB tunnel handshake magic mismatch" }
            require(input.readUnsignedByte() == VERSION) { "Unsupported USB tunnel version" }
            require(input.readUnsignedByte() == CHANNEL_READY) { "Quest did not send USB ready message" }
            input.readUnsignedShort()
            val length = input.readInt()
            require(length in 1..128) { "Invalid USB tunnel handshake length" }
            val ready = ByteArray(length)
            input.readFully(ready)
            require(ready.toString(Charsets.UTF_8) == READY_TEXT) { "Unexpected Quest USB tunnel handshake" }
            output = DataOutputStream(BufferedOutputStream(connection.getOutputStream()))
        } catch (error: Exception) {
            try { connection.close() } catch (_: Exception) {}
            if (socket === connection) socket = null
            throw error
        }
        running = true
        reader = Thread({
            try {
                while (running && !connection.isClosed) {
                    val frameMagic = input.readInt()
                    require(frameMagic == TUNNEL_MAGIC) { "Invalid USB tunnel frame magic" }
                    val version = input.readUnsignedByte()
                    require(version == VERSION) { "Unsupported USB tunnel version: $version" }
                    val channel = input.readUnsignedByte()
                    input.readUnsignedShort()
                    val payloadLength = input.readInt()
                    require(payloadLength in 0..MAX_PACKET_BYTES) { "Invalid USB tunnel packet length" }
                    val payload = ByteArray(payloadLength)
                    input.readFully(payload)
                    when (channel) {
                        CHANNEL_TRACKING -> onTracking(payload.toString(Charsets.UTF_8))
                        CHANNEL_CONTROL -> onControl(payload.toString(Charsets.UTF_8))
                        else -> throw IllegalArgumentException("Unexpected Quest USB tunnel channel: $channel")
                    }
                }
            } catch (error: Exception) {
                if (running) onStatus("USB tunnel receiver stopped: " + (error.message ?: "connection closed"))
            } finally {
                running = false
                try { connection.close() } catch (_: Exception) {}
                if (socket === connection) socket = null
                output = null
                writer?.interrupt()
                clockSync?.interrupt()
                outgoing.clear()
            }
        }, "AndroidVR-USB-Tunnel-Reader").apply { isDaemon = true; start() }
        writer = Thread({
            try {
                while (running) {
                    val packet = try {
                        outgoing.poll(100, TimeUnit.MILLISECONDS)
                    } catch (_: InterruptedException) {
                        break
                    } ?: continue
                    if (!writeChannel(packet.channel, packet.bytes)) break
                }
            } finally {
                outgoing.clear()
            }
        }, "AndroidVR-USB-Tunnel-Writer").apply { isDaemon = true; start() }
        clockSync = Thread({
            while (running) {
                val hostSendNs = SystemClock.elapsedRealtimeNanos()
                val ping = JSONObject()
                    .put("type", "clock_ping")
                    .put("host_send_ns", hostSendNs)
                    .toString()
                sendControl(ping)
                try { Thread.sleep(1_000L) } catch (_: InterruptedException) { break }
            }
        }, "AndroidVR-USB-Clock-Sync").apply { isDaemon = true; start() }
        onStatus("ADB USB tunnel connected to Quest")
    }

    fun sendVideo(frame: EncodedAccessUnit, width: Int, height: Int, frameId: Long, packedStereo: Boolean = true): Boolean {
        if (frame.bytes.isEmpty() || frame.bytes.size > MAX_PACKET_BYTES - VIDEO_METADATA_BYTES - AVRM_HEADER_BYTES ||
            width <= 0 || height <= 0 || width % 2 != 0) return false
        val packet = java.io.ByteArrayOutputStream(VIDEO_METADATA_BYTES + frame.bytes.size)
        DataOutputStream(packet).use { data ->
            val keyFrame = (frame.flags and 1) != 0
            val codecConfig = (frame.flags and 2) != 0
            val flags = (if (keyFrame) FLAG_KEY_FRAME else 0) or
                (if (codecConfig) FLAG_CODEC_CONFIG else 0)
            data.writeInt(AVRM_MAGIC)
            data.writeByte(VERSION)
            data.writeByte(CHANNEL_VIDEO)
            data.writeShort(flags)
            data.writeInt(VIDEO_METADATA_BYTES + frame.bytes.size)
            data.writeLong(sequence.getAndIncrement())
            data.writeLong(frameId)
            data.writeLong(frame.presentationTimeUs * 1000L)
            data.writeInt(width)
            data.writeInt(height)
            data.writeByte(if (packedStereo) EYE_PACKED_STEREO else EYE_MONO)
            data.writeByte(CODEC_H264)
            data.writeShort(0)
            data.write(frame.bytes)
        }
        if (!running) return false
        val isPriorityFrame = (frame.flags and (FLAG_CODEC_CONFIG or FLAG_KEY_FRAME)) != 0
        return enqueue(OutboundPacket(CHANNEL_VIDEO, packet.toByteArray(), isPriorityFrame))
    }

    fun sendControl(json: String): Boolean {
        if (!running || json.length > MAX_CONTROL_CHARS) return false
        return enqueue(OutboundPacket(CHANNEL_CONTROL, json.toByteArray(Charsets.UTF_8), true))
    }

    private fun enqueue(packet: OutboundPacket): Boolean {
        if (outgoing.offer(packet)) return true
        val iterator = outgoing.iterator()
        var removed = false
        while (iterator.hasNext()) {
            val queued = iterator.next()
            if (!queued.priority && (packet.priority || queued.channel == CHANNEL_VIDEO)) {
                outgoing.remove(queued)
                removed = true
                break
            }
        }
        if (!removed) return false
        return outgoing.offer(packet)
    }

    private fun writeChannel(channel: Int, payload: ByteArray): Boolean {
        val stream = output ?: return false
        return synchronized(writeLock) {
            try {
                stream.writeInt(TUNNEL_MAGIC)
                stream.writeByte(VERSION)
                stream.writeByte(channel)
                stream.writeShort(0)
                stream.writeInt(payload.size)
                stream.write(payload)
                stream.flush()
                true
            } catch (error: Exception) {
                onStatus("USB tunnel send failed: " + (error.message ?: "connection error"))
                close()
                false
            }
        }
    }

    fun close() {
        running = false
        outgoing.clear()
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        output = null
        reader?.interrupt()
        writer?.interrupt()
        clockSync?.interrupt()
        reader = null
        writer = null
        clockSync = null
    }

    companion object {
        const val DEFAULT_PORT = 47877
        private const val TUNNEL_MAGIC = 0x41565554 // AVUT
        private const val AVRM_MAGIC = 0x4156524D // AVRM
        private const val VERSION = 1
        private const val CHANNEL_READY = 1
        private const val CHANNEL_VIDEO = 2
        private const val CHANNEL_TRACKING = 3
        private const val CHANNEL_CONTROL = 4
        private const val FLAG_KEY_FRAME = 1
        private const val FLAG_CODEC_CONFIG = 2
        private const val EYE_MONO = 1
        private const val EYE_PACKED_STEREO = 2
        private const val CODEC_H264 = 1
        private const val AVRM_HEADER_BYTES = 20
        private const val VIDEO_METADATA_BYTES = 28
        private const val MAX_PACKET_BYTES = 8 * 1024 * 1024
        private const val MAX_CONTROL_CHARS = 32 * 1024
        private const val READY_TEXT = "ANDROIDVR_USB_READY"
    }
}

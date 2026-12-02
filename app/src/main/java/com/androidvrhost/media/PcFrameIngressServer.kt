package com.androidvrhost.media

import android.media.MediaCodec
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/** Accepts packed-stereo H.264 access units from a Windows PC runtime bridge. */
class PcFrameIngressServer(
    private val port: Int = DEFAULT_PORT,
    private val onFrame: (EncodedAccessUnit, Int, Int, Long) -> Unit,
    private val onStatus: (String) -> Unit
) {
    @Volatile private var running = false
    @Volatile private var server: ServerSocket? = null
    @Volatile private var client: Socket? = null
    @Volatile private var output: DataOutputStream? = null
    private val writeLock = Any()
    private data class OutboundPacket(val channel: Int, val bytes: ByteArray, val priority: Boolean)
    private val outgoing = ArrayBlockingQueue<OutboundPacket>(8)
    @Volatile private var writerThread: Thread? = null
    private var worker: Thread? = null

    val isRunning: Boolean get() = running

    fun start() {
        if (running) return
        running = true
        worker = Thread({
            try {
                ServerSocket(port).use { listener ->
                    server = listener
                    onStatus("PC runtime bridge listening on TCP $port")
                    while (running) {
                        val accepted = listener.accept()
                        client = accepted
                        accepted.tcpNoDelay = true
                        accepted.keepAlive = true
                        var writer: Thread? = null
                        try {
                            val input = DataInputStream(BufferedInputStream(accepted.getInputStream()))
                            val helloLine = readUtf8Line(input, MAX_HELLO_CHARS)
                                ?: error("PC bridge closed before hello")
                            require(helloLine.length <= MAX_HELLO_CHARS) { "PC bridge hello too large" }
                            val hello = JSONObject(helloLine)
                            require(hello.optString("type") == "pc_runtime_hello") { "Unexpected PC bridge hello" }
                            require(hello.optInt("protocol_major", -1) == 1) { "PC bridge protocol mismatch" }
                            val backend = hello.optString("backend")
                            require(backend in SUPPORTED_BACKENDS) { "Unsupported PC runtime backend: $backend" }
                            require(hello.optString("codec") == "h264") { "Only H.264 PC input is currently supported" }
                            require(hello.optString("eye_layout") == "packed_sbs") {
                                "PC input must be packed side-by-side stereo"
                            }
                            val stream = DataOutputStream(BufferedOutputStream(accepted.getOutputStream()))
                            val ready = JSONObject()
                                .put("type", "pc_runtime_ready")
                                .put("protocol_major", 1)
                                .put("video_port", port)
                                .put("backend", backend).toString() + "\n"
                            stream.write(ready.toByteArray(Charsets.UTF_8))
                            stream.flush()
                            output = stream
                            outgoing.clear()
                            outgoing.offer(
                                OutboundPacket(
                                    CHANNEL_CONTROL,
                                    JSONObject().put("type", "request_keyframe").toString().toByteArray(Charsets.UTF_8),
                                    true
                                )
                            )
                            onStatus("PC runtime bridge connected: $backend")
                            writer = Thread({
                                while (running && client === accepted) {
                                    val packet = try {
                                        outgoing.poll(100, TimeUnit.MILLISECONDS)
                                    } catch (_: InterruptedException) {
                                        break
                                    } ?: continue
                                    if (!writePacket(stream, packet)) break
                                }
                            }, "AndroidVR-PC-Tracking-Writer").apply {
                                isDaemon = true
                                writerThread = this
                                start()
                            }
                            while (running && !accepted.isClosed) {
                                val packet = readAvrmPacket(input)
                                onFrame(packet.unit, packet.width, packet.height, packet.frameId)
                            }
                        } catch (error: Exception) {
                            if (running) onStatus("PC runtime bridge disconnected: " +
                                (error.message ?: "connection closed"))
                        } finally {
                            try { accepted.close() } catch (_: Exception) {}
                            if (client === accepted) client = null
                            output = null
                            writer?.interrupt()
                            if (writerThread === writer) writerThread = null
                            outgoing.clear()
                        }
                    }
                }
            } catch (error: Exception) {
                if (running) onStatus("PC runtime ingress error: " + (error.message ?: "unknown"))
            } finally {
                running = false
                server = null
            }
        }, "AndroidVR-PC-Frame-Ingress").apply { isDaemon = true; start() }
    }

    private fun readUtf8Line(input: DataInputStream, maximumChars: Int): String? {
        val bytes = java.io.ByteArrayOutputStream()
        while (bytes.size() <= maximumChars) {
            val value = input.read()
            if (value < 0) return if (bytes.size() == 0) null else bytes.toString("UTF-8")
            if (value == 10) return bytes.toString("UTF-8").trimEnd('\r')
            bytes.write(value)
        }
        throw IllegalArgumentException("PC bridge hello too large")
    }

    private data class ParsedFrame(
        val unit: EncodedAccessUnit,
        val width: Int,
        val height: Int,
        val frameId: Long
    )

    private fun readAvrmPacket(input: DataInputStream): ParsedFrame {
        val header = ByteArray(HEADER_BYTES)
        input.readFully(header)
        val packetHeader = DataInputStream(ByteArrayInputStream(header))
        require(packetHeader.readInt() == AVRM_MAGIC) { "Invalid AVRM packet magic" }
        require(packetHeader.readUnsignedByte() == VERSION) { "Unsupported AVRM version" }
        require(packetHeader.readUnsignedByte() == CHANNEL_VIDEO) { "Unexpected AVRM channel" }
        val flags = packetHeader.readUnsignedShort()
        val payloadLength = packetHeader.readInt()
        packetHeader.readLong()
        require(payloadLength in VIDEO_METADATA_BYTES..MAX_PACKET_BYTES) { "Invalid AVRM payload length" }

        val payload = ByteArray(payloadLength)
        input.readFully(payload)
        val metadata = DataInputStream(ByteArrayInputStream(payload))
        val frameId = metadata.readLong()
        val presentationTimeNs = metadata.readLong()
        val width = metadata.readInt()
        val height = metadata.readInt()
        val eyeLayout = metadata.readUnsignedByte()
        val codec = metadata.readUnsignedByte()
        metadata.readUnsignedShort()
        require(width > 0 && height > 0 && width % 2 == 0) { "Invalid PC frame dimensions" }
        require(payloadLength > VIDEO_METADATA_BYTES) { "Empty PC video access unit" }
        require(eyeLayout == EYE_PACKED_STEREO) { "PC bridge must send packed side-by-side stereo" }
        require(codec == CODEC_H264) { "Unsupported PC video codec" }
        val bytes = ByteArray(payloadLength - VIDEO_METADATA_BYTES)
        metadata.readFully(bytes)
        val codecFlags = (if ((flags and FLAG_CODEC_CONFIG) != 0)
            MediaCodec.BUFFER_FLAG_CODEC_CONFIG else 0) or
            (if ((flags and FLAG_KEY_FRAME) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        return ParsedFrame(
            EncodedAccessUnit(bytes, presentationTimeNs / 1000L, codecFlags),
            width, height, frameId
        )
    }

    /** Queues Quest tracking JSON for the PC bridge without blocking the tracking receiver. */
    fun sendTracking(json: String): Boolean {
        if (client == null || json.length > MAX_TRACKING_CHARS) return false
        return enqueue(OutboundPacket(CHANNEL_TRACKING, json.toByteArray(Charsets.UTF_8), false))
    }

    /** Sends PC-side control requests such as keyframe requests. */
    fun sendControl(json: String): Boolean {
        if (client == null || json.length > MAX_CONTROL_CHARS) return false
        return enqueue(OutboundPacket(CHANNEL_CONTROL, json.toByteArray(Charsets.UTF_8), true))
    }

    private fun enqueue(packet: OutboundPacket): Boolean {
        if (outgoing.offer(packet)) return true
        val iterator = outgoing.iterator()
        var removed = false
        while (iterator.hasNext()) {
            val queued = iterator.next()
            if (!queued.priority || packet.priority) {
                outgoing.remove(queued)
                removed = true
                break
            }
        }
        if (!removed) return false
        return outgoing.offer(packet)
    }

    private fun writePacket(stream: DataOutputStream, packet: OutboundPacket): Boolean {
        if (packet.bytes.size > MAX_TRACKING_BYTES) return false
        return synchronized(writeLock) {
            try {
                stream.writeInt(AVTR_MAGIC)
                stream.writeByte(VERSION)
                stream.writeByte(packet.channel)
                stream.writeShort(0)
                stream.writeInt(packet.bytes.size)
                stream.write(packet.bytes)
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
        try { server?.close() } catch (_: Exception) {}
        writerThread?.interrupt()
        outgoing.clear()
        worker?.interrupt()
        worker = null
    }

    companion object {
        const val DEFAULT_PORT = 47780
        private const val AVRM_MAGIC = 0x4156524D
        private const val AVTR_MAGIC = 0x41565452
        private const val CHANNEL_TRACKING = 3
        private const val CHANNEL_CONTROL = 4
        private const val MAX_TRACKING_BYTES = 32 * 1024
        private const val MAX_TRACKING_CHARS = 32 * 1024
        private const val MAX_CONTROL_CHARS = 32 * 1024
        private const val VERSION = 1
        private const val CHANNEL_VIDEO = 2
        private const val FLAG_KEY_FRAME = 1
        private const val FLAG_CODEC_CONFIG = 2
        private const val EYE_PACKED_STEREO = 2
        private const val CODEC_H264 = 1
        private const val HEADER_BYTES = 20
        private const val VIDEO_METADATA_BYTES = 28
        private const val MAX_PACKET_BYTES = 8 * 1024 * 1024
        private const val MAX_HELLO_CHARS = 4096
        private val SUPPORTED_BACKENDS = setOf("openxr", "openvr", "oculus_pc")
    }
}

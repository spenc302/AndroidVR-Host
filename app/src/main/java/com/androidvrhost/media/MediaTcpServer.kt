package com.androidvrhost.media

import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.atomic.AtomicLong

/**
 * Dedicated Wi-Fi media channel. Control remains on TCP 47777; video uses 47778.
 * One Quest receiver is accepted at a time. Calls to sendFrame never queue frames.
 */
class MediaTcpServer(
    private val port: Int = DEFAULT_PORT,
    private val onStatus: (String) -> Unit = {}
) {
    @Volatile private var running = false
    @Volatile private var client: Socket? = null
    @Volatile private var output: DataOutputStream? = null
    private var worker: Thread? = null
    private val sequence = AtomicLong(0)
    @Volatile private var cachedCodecConfig: CodecConfig? = null

    private data class CodecConfig(val bytes: ByteArray, val width: Int, val height: Int)

    fun start() {
        if (running) return
        running = true
        worker = Thread({
            try {
                ServerSocket(port).use { server ->
                    serverSocket = server
                    onStatus("Media listener on TCP $port")
                    while (running) {
                        val accepted = server.accept()
                        accepted.tcpNoDelay = true
                        accepted.keepAlive = true
                        client = accepted
                        output = DataOutputStream(BufferedOutputStream(accepted.getOutputStream()))
                        cachedCodecConfig?.let { cached ->
                            sendFrame(EncodedAccessUnit(cached.bytes, 0L, 2),
                                cached.width, cached.height, 0L)
                        }
                        onStatus("Media receiver connected")
                        try {
                            while (running && !accepted.isClosed) Thread.sleep(250)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                        } finally {
                            try { accepted.close() } catch (_: Exception) {}
                            client = null
                            output = null
                            if (running) onStatus("Media receiver disconnected")
                        }
                    }
                }
            } catch (e: Exception) {
                if (running) onStatus("Media server error: ${e.message ?: "unknown"}")
            } finally {
                running = false
                serverSocket = null
            }
        }, "AndroidVR-MediaServer").apply { isDaemon = true; start() }
    }

    @Volatile private var serverSocket: ServerSocket? = null

    /** Sends the encoder's SPS/PPS bytes before the first keyframe when available. */
    fun sendCodecConfig(bytes: ByteArray, width: Int, height: Int): Boolean {
        if (bytes.isEmpty()) return false
        cachedCodecConfig = CodecConfig(bytes.copyOf(), width, height)
        return sendFrame(EncodedAccessUnit(bytes, 0L, 2), width, height, 0L)
    }

    /** Returns false when no receiver is connected or a frame could not be sent. */
    @Synchronized
    fun sendFrame(frame: EncodedAccessUnit, width: Int, height: Int, frameId: Long): Boolean {
        val stream = output ?: return false
        if (frame.bytes.isEmpty() || frame.bytes.size > MAX_PACKET_BYTES - VIDEO_METADATA_BYTES) return false
        return try {
            val keyFrame = (frame.flags and 1) != 0
            val payloadLength = VIDEO_METADATA_BYTES + frame.bytes.size
            stream.writeInt(MAGIC)
            stream.writeByte(VERSION)
            stream.writeByte(CHANNEL_VIDEO)
            val codecConfig = (frame.flags and 2) != 0
            val packetFlags = (if (keyFrame) FLAG_KEY_FRAME else 0) or
                (if (codecConfig) FLAG_CODEC_CONFIG else 0)
            stream.writeShort(packetFlags)
            stream.writeInt(payloadLength)
            stream.writeLong(sequence.getAndIncrement())
            stream.writeLong(frameId)
            stream.writeLong(frame.presentationTimeUs * 1000L)
            stream.writeInt(width)
            stream.writeInt(height)
            stream.writeByte(EYE_PACKED_STEREO)
            stream.writeByte(CODEC_H264)
            stream.writeShort(0)
            stream.write(frame.bytes)
            stream.flush()
            true
        } catch (e: Exception) {
            try { client?.close() } catch (_: Exception) {}
            client = null
            output = null
            onStatus("Media send failed: ${e.message ?: "connection error"}")
            false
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
        const val DEFAULT_PORT = 47778
        private const val MAGIC = 0x4156524D // AVRM
        private const val VERSION = 1
        private const val CHANNEL_VIDEO = 2
        private const val FLAG_KEY_FRAME = 1
        private const val FLAG_CODEC_CONFIG = 2
        private const val EYE_PACKED_STEREO = 2
        private const val CODEC_H264 = 1
        private const val VIDEO_METADATA_BYTES = 28
        private const val MAX_PACKET_BYTES = 8 * 1024 * 1024
    }
}

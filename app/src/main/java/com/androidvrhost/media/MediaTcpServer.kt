package com.androidvrhost.media

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Dedicated Wi-Fi media channel. Frames are queued with a bounded capacity;
 * stale frames are dropped rather than blocking the encoder drain thread.
 */
class MediaTcpServer(
    private val port: Int = DEFAULT_PORT,
    private val onStatus: (String) -> Unit = {}
) {
    @Volatile private var running = false
    @Volatile private var client: Socket? = null
    @Volatile private var serverSocket: ServerSocket? = null
    private var worker: Thread? = null
    @Volatile private var writerThread: Thread? = null
    private val sequence = AtomicLong(0)
    private data class OutboundPacket(val bytes: ByteArray, val priority: Boolean)
    private val queue = ArrayBlockingQueue<OutboundPacket>(4)
    private val queueLock = Any()
    @Volatile private var cachedCodecConfig: CodecConfig? = null

    private data class CodecConfig(val bytes: ByteArray, val width: Int, val height: Int, val packedStereo: Boolean)

    val isRunning: Boolean get() = running

    fun start() {
        if (running) return
        running = true
        worker = Thread({
            try {
                ServerSocket(port).use { server ->
                    serverSocket = server
                    onStatus("Media listener on TCP " + port)
                    while (running) {
                        val accepted = server.accept()
                        accepted.tcpNoDelay = true
                        accepted.keepAlive = true
                        accepted.soTimeout = 1_000
                        var monitor: Thread? = null
                        val stream = accepted.getOutputStream()
                        synchronized(queueLock) {
                            client = accepted
                            queue.clear()
                            cachedCodecConfig?.let { cached ->
                                queue.offer(OutboundPacket(encodePacket(
                                    EncodedAccessUnit(cached.bytes, 0L, 2),
                                    cached.width, cached.height, 0L, cached.packedStereo
                                ), true))
                            }
                        }
                        onStatus("Media receiver connected")
                        monitor = Thread({
                            try {
                                val input = accepted.getInputStream()
                                while (running && !accepted.isClosed) {
                                    try {
                                        if (input.read() < 0) break
                                        onStatus("Unexpected inbound data on media-only socket")
                                        break
                                    } catch (_: SocketTimeoutException) {
                                        // No client-to-host media messages are defined yet.
                                    }
                                }
                            } catch (_: Exception) {
                            } finally {
                                try { accepted.close() } catch (_: Exception) {}
                            }
                        }, "AndroidVR-Media-Disconnect-Monitor").apply {
                            isDaemon = true
                            start()
                        }
                        val writer = Thread({
                            try {
                                while (running && client === accepted && !accepted.isClosed) {
                                    val packet = try {
                                        queue.poll(100, TimeUnit.MILLISECONDS)
                                    } catch (_: InterruptedException) {
                                        break
                                    } ?: continue
                                    stream.write(packet.bytes)
                                    stream.flush()
                                }
                            } catch (error: Exception) {
                                if (running) onStatus("Media send failed: " +
                                    (error.message ?: "connection error"))
                                try { accepted.close() } catch (_: Exception) {}
                            }
                        }, "AndroidVR-Media-Writer").apply {
                            isDaemon = true
                            writerThread = this
                            start()
                        }
                        try {
                            while (running && !accepted.isClosed) Thread.sleep(250)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                        } finally {
                            writer.interrupt()
                            monitor?.interrupt()
                            if (writerThread === writer) writerThread = null
                            try { accepted.close() } catch (_: Exception) {}
                            synchronized(queueLock) {
                                if (client === accepted) client = null
                                queue.clear()
                            }
                            if (running) onStatus("Media receiver disconnected")
                        }
                    }
                }
            } catch (error: Exception) {
                if (running) onStatus("Media server error: " +
                    (error.message ?: "unknown"))
            } finally {
                running = false
                serverSocket = null
            }
        }, "AndroidVR-MediaServer").apply { isDaemon = true; start() }
    }

    /** Cache codec setup for the next receiver, even if no Quest is connected yet. */
    fun sendCodecConfig(bytes: ByteArray, width: Int, height: Int, packedStereo: Boolean = true): Boolean {
        if (bytes.isEmpty()) return false
        cachedCodecConfig = CodecConfig(bytes.copyOf(), width, height, packedStereo)
        return sendFrame(EncodedAccessUnit(bytes, 0L, 2), width, height, 0L, packedStereo)
    }

    /** Queues a packet without blocking the encoder thread; drops the oldest stale frame if full. */
    fun sendFrame(frame: EncodedAccessUnit, width: Int, height: Int, frameId: Long, packedStereo: Boolean = true): Boolean {
        if (frame.bytes.isEmpty() || frame.bytes.size > MAX_PACKET_BYTES - VIDEO_METADATA_BYTES ||
            width <= 0 || height <= 0 || width % 2 != 0) return false
        val packet = encodePacket(frame, width, height, frameId, packedStereo)
        synchronized(queueLock) {
            if (!running || client == null) return false
            val codecConfig = (frame.flags and FLAG_CODEC_CONFIG) != 0
            val keyFrame = (frame.flags and FLAG_KEY_FRAME) != 0
            val outbound = OutboundPacket(packet, codecConfig || keyFrame)
            if (queue.offer(outbound)) return true
            if (codecConfig) {
                queue.clear()
                return queue.offer(outbound)
            }
            val iterator = queue.iterator()
            var removed = false
            while (iterator.hasNext()) {
                val queued = iterator.next()
                if (!queued.priority) {
                    queue.remove(queued)
                    removed = true
                    break
                }
            }
            if (!removed) return false
            return queue.offer(outbound)
        }
    }

    private fun encodePacket(
        frame: EncodedAccessUnit,
        width: Int,
        height: Int,
        frameId: Long,
        packedStereo: Boolean
    ): ByteArray {
        val payloadLength = VIDEO_METADATA_BYTES + frame.bytes.size
        val packet = ByteArrayOutputStream(HEADER_BYTES + payloadLength)
        DataOutputStream(packet).use { data ->
            val keyFrame = (frame.flags and FLAG_KEY_FRAME) != 0
            val codecConfig = (frame.flags and FLAG_CODEC_CONFIG) != 0
            val flags = (if (keyFrame) FLAG_KEY_FRAME else 0) or
                (if (codecConfig) FLAG_CODEC_CONFIG else 0)
            data.writeInt(MAGIC)
            data.writeByte(VERSION)
            data.writeByte(CHANNEL_VIDEO)
            data.writeShort(flags)
            data.writeInt(payloadLength)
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
        return packet.toByteArray()
    }

    fun stop() {
        running = false
        try { client?.close() } catch (_: Exception) {}
        try { serverSocket?.close() } catch (_: Exception) {}
        writerThread?.interrupt()
        worker?.interrupt()
        queue.clear()
        worker = null
        writerThread = null
    }

    companion object {
        const val DEFAULT_PORT = 47778
        private const val MAGIC = 0x4156524D // AVRM
        private const val VERSION = 1
        private const val CHANNEL_VIDEO = 2
        private const val FLAG_KEY_FRAME = 1
        private const val FLAG_CODEC_CONFIG = 2
        private const val EYE_MONO = 1
        private const val EYE_PACKED_STEREO = 2
        private const val CODEC_H264 = 1
        private const val HEADER_BYTES = 20
        private const val VIDEO_METADATA_BYTES = 28
        private const val MAX_PACKET_BYTES = 8 * 1024 * 1024
    }
}

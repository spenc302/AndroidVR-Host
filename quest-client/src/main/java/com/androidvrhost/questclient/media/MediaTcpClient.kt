package com.androidvrhost.questclient.media

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.Socket

data class VideoAccessUnit(
    val frameId: Long,
    val presentationTimeNs: Long,
    val width: Int,
    val height: Int,
    val packedStereo: Boolean,
    val codec: Int,
    val keyFrame: Boolean,
    val codecConfig: Boolean,
    val bytes: ByteArray
)

/** Blocking media receiver. Run readLoop on a worker thread, never the UI thread. */
class MediaTcpClient {
    @Volatile private var socket: Socket? = null

    fun readLoop(host: String, port: Int = DEFAULT_PORT, onFrame: (VideoAccessUnit) -> Unit) {
        val connection = Socket()
        socket = connection
        try {
            connection.tcpNoDelay = true
            connection.connect(InetSocketAddress(host, port), 5_000)
            val input = DataInputStream(BufferedInputStream(connection.getInputStream()))
            while (!connection.isClosed) {
                val magic = input.readInt()
                require(magic == MAGIC) { "Invalid media packet magic" }
                val version = input.readUnsignedByte()
                require(version == 1) { "Unsupported media protocol version: $version" }
                val channel = input.readUnsignedByte()
                require(channel == CHANNEL_VIDEO) { "Unexpected media channel: $channel" }
                val flags = input.readUnsignedShort()
                val payloadLength = input.readInt()
                input.readLong() // transport sequence
                require(payloadLength in VIDEO_METADATA_BYTES..MAX_PACKET_BYTES) {
                    "Invalid media payload length: $payloadLength"
                }

                val frameId = input.readLong()
                val ptsNs = input.readLong()
                val width = input.readInt()
                val height = input.readInt()
                val eyeMode = input.readUnsignedByte()
                val codec = input.readUnsignedByte()
                input.readUnsignedShort() // reserved
                require(width > 0 && height > 0) { "Invalid video dimensions" }
                require(eyeMode == EYE_MONO || eyeMode == EYE_PACKED_STEREO) { "Unsupported eye layout: $eyeMode" }
                require(codec == CODEC_H264) { "Unsupported video codec: $codec" }

                val dataLength = payloadLength - VIDEO_METADATA_BYTES
                val bytes = ByteArray(dataLength)
                input.readFully(bytes)
                onFrame(VideoAccessUnit(
                    frameId, ptsNs, width, height, eyeMode == EYE_PACKED_STEREO, codec,
                    (flags and FLAG_KEY_FRAME) != 0,
                    (flags and FLAG_CODEC_CONFIG) != 0, bytes
                ))
            }
        } finally {
            try { connection.close() } catch (_: Exception) {}
            if (socket === connection) socket = null
        }
    }

    fun close() {
        try { socket?.close() } catch (_: Exception) {}
        socket = null
    }

    companion object {
        /** Decodes one complete AVRM video packet carried inside the USB tunnel. */
        fun decodePacket(packet: ByteArray): VideoAccessUnit {
            require(packet.size >= HEADER_BYTES + VIDEO_METADATA_BYTES) { "Truncated AVRM packet" }
            DataInputStream(ByteArrayInputStream(packet)).use { input ->
                require(input.readInt() == MAGIC) { "Invalid media packet magic" }
                val version = input.readUnsignedByte()
                require(version == 1) { "Unsupported media protocol version: $version" }
                val channel = input.readUnsignedByte()
                require(channel == CHANNEL_VIDEO) { "Unexpected media channel: $channel" }
                val flags = input.readUnsignedShort()
                val payloadLength = input.readInt()
                input.readLong()
                require(payloadLength in VIDEO_METADATA_BYTES..MAX_PACKET_BYTES) {
                    "Invalid media payload length: $payloadLength"
                }
                require(packet.size == HEADER_BYTES + payloadLength) { "AVRM packet length mismatch" }
                val frameId = input.readLong()
                val ptsNs = input.readLong()
                val width = input.readInt()
                val height = input.readInt()
                val eyeMode = input.readUnsignedByte()
                val codec = input.readUnsignedByte()
                input.readUnsignedShort()
                require(width > 0 && height > 0) { "Invalid video dimensions" }
                require(eyeMode == EYE_MONO || eyeMode == EYE_PACKED_STEREO) { "Unsupported eye layout: $eyeMode" }
                require(codec == CODEC_H264) { "Unsupported video codec: $codec" }
                val bytes = ByteArray(payloadLength - VIDEO_METADATA_BYTES)
                input.readFully(bytes)
                return VideoAccessUnit(
                    frameId, ptsNs, width, height, eyeMode == EYE_PACKED_STEREO, codec,
                    (flags and FLAG_KEY_FRAME) != 0,
                    (flags and FLAG_CODEC_CONFIG) != 0, bytes
                )
            }
        }

        const val DEFAULT_PORT = 47778
        private const val MAGIC = 0x4156524D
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

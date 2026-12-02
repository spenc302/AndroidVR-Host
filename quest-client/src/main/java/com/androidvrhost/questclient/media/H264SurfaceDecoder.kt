package com.androidvrhost.questclient.media

import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface

/**
 * H.264 access-unit decoder. The caller supplies an output Surface; an eventual
 * OpenXR renderer must provide a Surface backed by its supported texture path.
 */
class H264SurfaceDecoder(
    private val width: Int,
    private val height: Int,
    private val outputSurface: Surface
) {
    private var codec: MediaCodec? = null

    fun start() {
        check(codec == null) { "Decoder already started" }
        require(width > 0 && height > 0)
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
        val decoder = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try {
            decoder.configure(format, outputSurface, null, 0)
            decoder.start()
            codec = decoder
        } catch (error: Exception) {
            try { decoder.release() } catch (_: Exception) {}
            throw error
        }
    }

    /** Queues a packet received from MediaTcpClient. */
    fun queueAccessUnit(frame: VideoAccessUnit): Boolean {
        require(frame.width == width && frame.height == height) {
            "Video dimensions changed; recreate the decoder for ${frame.width}x${frame.height}"
        }
        val flags = (if (frame.codecConfig) MediaCodec.BUFFER_FLAG_CODEC_CONFIG else 0) or
            (if (frame.keyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        return queueAccessUnit(frame.bytes, frame.presentationTimeNs / 1000L, flags)
    }

    /** Queues one complete H.264 access unit; false means no input slot is ready. */
    fun queueAccessUnit(bytes: ByteArray, presentationTimeUs: Long, flags: Int = 0): Boolean {
        val active = codec ?: return false
        val index = active.dequeueInputBuffer(0)
        if (index < 0) return false
        val input = active.getInputBuffer(index)
            ?: throw IllegalStateException("Decoder returned a null input buffer")
        input.clear()
        if (bytes.size > input.remaining()) {
            active.queueInputBuffer(index, 0, 0, presentationTimeUs, 0)
            throw IllegalArgumentException("H.264 access unit exceeds decoder input buffer")
        }
        input.put(bytes)
        active.queueInputBuffer(index, 0, bytes.size, presentationTimeUs, flags)
        return true
    }

    /** Releases decoded output to the supplied Surface. */
    fun renderAvailable(maxFrames: Int = 4): Int {
        val active = codec ?: return 0
        val info = MediaCodec.BufferInfo()
        var rendered = 0
        while (rendered < maxFrames) {
            val index = active.dequeueOutputBuffer(info, 0)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) break
            if (index >= 0) {
                active.releaseOutputBuffer(index, true)
                rendered++
            }
        }
        return rendered
    }

    fun stop() {
        val active = codec ?: return
        codec = null
        try { active.stop() } catch (_: Exception) {}
        try { active.release() } catch (_: Exception) {}
    }
}

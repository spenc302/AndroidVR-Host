package com.androidvrhost.media

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Bundle
import android.media.MediaCodecInfo
import android.os.Build
import android.view.Surface
import java.nio.ByteBuffer

data class EncodedAccessUnit(
    val bytes: ByteArray,
    val presentationTimeUs: Long,
    val flags: Int
)

/**
 * Surface-input H.264 encoder. A renderer or MediaProjection source writes into
 * [inputSurface]; this class performs hardware codec setup and output draining.
 */
class H264SurfaceEncoder(
    private val width: Int,
    private val height: Int,
    private val bitRate: Int = 20_000_000,
    private val frameRate: Int = 72,
    private val onAccessUnit: (EncodedAccessUnit) -> Unit,
    private val onOutputFormat: (MediaFormat) -> Unit = {}
) {
    private var codec: MediaCodec? = null
    var inputSurface: Surface? = null
        private set

    fun start() {
        check(codec == null) { "Encoder already started" }
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0)
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            if (Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = encoder.createInputSurface()
            encoder.start()
            codec = encoder
        } catch (error: Exception) {
            try { inputSurface?.release() } catch (_: Exception) {}
            inputSurface = null
            try { encoder.release() } catch (_: Exception) {}
            throw error
        }
    }

    /** Drain currently available output; call repeatedly from a dedicated worker. */
    fun drainAvailable(timeoutUs: Long = 0L): Int {
        val active = codec ?: return 0
        val info = MediaCodec.BufferInfo()
        var drained = 0
        var timeout = timeoutUs
        while (true) {
            when (val index = active.dequeueOutputBuffer(info, timeout)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> return drained
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onOutputFormat(active.outputFormat)
                    timeout = 0L
                }
                MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> timeout = 0L
                else -> {
                    if (index >= 0) {
                        try {
                            if (info.size > 0) {
                                val buffer: ByteBuffer = active.getOutputBuffer(index)
                                    ?: throw IllegalStateException("Encoder returned a null output buffer")
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                val bytes = ByteArray(info.size)
                                buffer.get(bytes)
                                onAccessUnit(EncodedAccessUnit(bytes, info.presentationTimeUs, info.flags))
                            }
                        } finally {
                            active.releaseOutputBuffer(index, false)
                        }
                        drained++
                        timeout = 0L
                    } else {
                        return drained
                    }
                }
            }
        }
    }

    companion object {
        /** Combines AVC SPS/PPS codec-specific data from MediaCodec's output format. */
        fun extractCodecSpecificData(format: MediaFormat): ByteArray {
            val parts = listOf("csd-0", "csd-1").mapNotNull { key ->
                if (!format.containsKey(key)) null
                else format.getByteBuffer(key)?.duplicate()?.let { buffer ->
                    ByteArray(buffer.remaining()).also { buffer.get(it) }
                }
            }
            val total = parts.sumOf { it.size }
            val combined = ByteArray(total)
            var offset = 0
            for (part in parts) {
                part.copyInto(combined, offset)
                offset += part.size
            }
            return combined
        }
    }

    fun signalEndOfInput() {
        codec?.signalEndOfInputStream()
    }

    fun requestKeyFrame() {
        if (codec == null) return
        try {
            codec?.setParameters(Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            })
        } catch (_: Exception) {
            // Some hardware encoders do not support runtime sync-frame requests.
        }
    }

    fun stop() {
        val active = codec ?: return
        codec = null
        try { active.stop() } catch (_: Exception) {}
        try { active.release() } catch (_: Exception) {}
        try { inputSurface?.release() } catch (_: Exception) {}
        inputSurface = null
    }
}


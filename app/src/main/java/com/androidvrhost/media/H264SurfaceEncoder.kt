package com.androidvrhost.media

import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import java.nio.ByteBuffer

data class EncodedAccessUnit(
    val bytes: ByteArray,
    val presentationTimeUs: Long,
    val flags: Int
)

/**
 * Surface-input H.264 encoder. A renderer must draw packed side-by-side stereo
 * into [inputSurface]; this class only performs hardware codec setup/draining.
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
                MediaCodecInfoCompat.COLOR_FORMAT_SURFACE)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_BITRATE_MODE,
                MediaCodecInfoCompat.BITRATE_MODE_LOW_LATENCY)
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

    fun signalEndOfInput() {
        codec?.signalEndOfInputStream()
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

private object MediaCodecInfoCompat {
    const val COLOR_FORMAT_SURFACE = 0x7F000789
    const val BITRATE_MODE_LOW_LATENCY = 2
}

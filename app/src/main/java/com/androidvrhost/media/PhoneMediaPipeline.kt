package com.androidvrhost.media

import android.media.MediaCodec
import android.view.Surface
import java.util.concurrent.atomic.AtomicLong

/**
 * Wires the phone's H.264 encoder output directly into the media TCP server.
 * The returned Surface can feed a stereo renderer or Android MediaProjection.
 * packedStereo controls whether packets contain SBS eye images or mono screen content.
 */
class PhoneMediaPipeline(
    private val mediaServer: MediaTcpServer,
    private val width: Int,
    private val height: Int,
    private val bitRate: Int = 20_000_000,
    private val frameRate: Int = 72,
    private val onError: (String) -> Unit = {},
    private val onEncodedAccessUnit: ((EncodedAccessUnit, Int, Int, Long, Boolean) -> Unit)? = null,
    private val packedStereo: Boolean = true,
    private val sendToWifi: () -> Boolean = { true }
) {
    @Volatile private var running = false
    private var encoder: H264SurfaceEncoder? = null
    private var drainThread: Thread? = null
    private val frameIds = AtomicLong(0)

    fun start(): Surface {
        check(!running) { "Media pipeline is already running" }
        val created = H264SurfaceEncoder(
            width = width,
            height = height,
            bitRate = bitRate,
            frameRate = frameRate,
            onAccessUnit = { unit ->
                if ((unit.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    if (sendToWifi()) mediaServer.sendCodecConfig(unit.bytes, width, height, packedStereo)
                    onEncodedAccessUnit?.invoke(unit, width, height, 0L, packedStereo)
                } else {
                    val frameId = frameIds.getAndIncrement()
                    if (sendToWifi()) mediaServer.sendFrame(unit, width, height, frameId, packedStereo)
                    onEncodedAccessUnit?.invoke(unit, width, height, frameId, packedStereo)
                }
            },
            onOutputFormat = { format ->
                val codecData = H264SurfaceEncoder.extractCodecSpecificData(format)
                if (codecData.isNotEmpty()) {
                    if (sendToWifi()) mediaServer.sendCodecConfig(codecData, width, height, packedStereo)
                    onEncodedAccessUnit?.invoke(
                        EncodedAccessUnit(codecData, 0L, MediaCodec.BUFFER_FLAG_CODEC_CONFIG),
                        width, height, 0L, packedStereo
                    )
                }
            }
        )
        created.start()
        val surface = checkNotNull(created.inputSurface)
        encoder = created
        running = true
        drainThread = Thread({
            while (running) {
                try {
                    created.drainAvailable(10_000L)
                } catch (error: Exception) {
                    running = false
                    onError(error.message ?: error.javaClass.simpleName)
                }
            }
        }, "AndroidVR-H264-Drain").apply { isDaemon = true; start() }
        return surface
    }

    fun requestKeyFrame() {
        encoder?.requestKeyFrame()
    }

    fun stop() {
        running = false
        drainThread?.interrupt()
        try { drainThread?.join(500) } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        drainThread = null
        encoder?.stop()
        encoder = null
    }
}

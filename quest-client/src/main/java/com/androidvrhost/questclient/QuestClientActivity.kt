package com.androidvrhost.questclient

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.view.Surface
import org.json.JSONArray
import org.json.JSONObject
import android.view.SurfaceTexture
import android.view.SurfaceView
import android.graphics.Typeface
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.androidvrhost.questclient.media.H264SurfaceDecoder
import com.androidvrhost.questclient.media.MediaTcpClient
import com.androidvrhost.questclient.transport.UsbTunnelServer
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class QuestClientActivity : Activity() {
    private lateinit var addressInput: EditText
    private lateinit var statusView: TextView
    private lateinit var mediaSurfaceView: SurfaceView
    @Volatile private var socket: Socket? = null
    @Volatile private var connected = false
    @Volatile private var mediaRunning = false
    private val mediaGeneration = AtomicLong(0L)
    @Volatile private var mediaClient: MediaTcpClient? = null
    @Volatile private var xrSurfaceTexture: SurfaceTexture? = null
    @Volatile private var xrVideoPackedStereo = true
    @Volatile private var xrVideoWidth = VIDEO_WIDTH
    @Volatile private var xrVideoHeight = VIDEO_HEIGHT
    @Volatile private var xrVideoSurface: Surface? = null
    @Volatile private var xrDecoder: H264SurfaceDecoder? = null
    @Volatile private var xrDecoderWidth = 0
    @Volatile private var xrDecoderHeight = 0
    @Volatile private var usbTunnelConnected = false
    @Volatile private var lastUsbVideoAtMs = 0L
    @Volatile private var openXrSessionActive = false
    private var usbTunnelServer: UsbTunnelServer? = null
    private val xrFrameAvailable = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()
    private val mediaExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        render()
        usbTunnelServer = UsbTunnelServer(
            onVideoPacket = { packet -> handleUsbVideoPacket(packet) },
            onTracking = { message -> setStatus("USB tunnel received tracking sample (" + message.length + " bytes)") },
            onControl = { message -> handleUsbControlMessage(message) },
            onStatus = { message ->
                val wasConnected = usbTunnelConnected
                usbTunnelConnected = message.startsWith("ADB USB tunnel connected")
                if (!wasConnected && usbTunnelConnected && mediaRunning && !openXrSessionActive) {
                    mediaGeneration.incrementAndGet()
                    mediaRunning = false
                    mediaClient?.close()
                    mediaClient = null
                }
                if (wasConnected && !usbTunnelConnected && openXrSessionActive) {
                    runOnUiThread {
                        if (!mediaRunning) xrVideoSurface?.let { startOpenXrMediaReceiver(it) }
                    }
                }
                setStatus(message)
            }
        ).also { it.start() }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveUi()
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveUi() {
        window.decorView.systemUiVisibility =
            (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }

    private fun render() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 40, 32, 32)
            setBackgroundColor(0xFF10151D.toInt())
        }
        fun label(value: String, size: Float, bold: Boolean = false) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(0xFFF2F5FA.toInt())
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

        page.addView(label("AndroidVR Client", 26f, true))
        page.addView(label("Quest companion · OpenXR, video and tracking", 14f).apply {
            setTextColor(0xFF9EADBF.toInt())
            setPadding(0, 6, 0, 24)
        })
        statusView = label("STATUS: DISCONNECTED", 18f, true)
        page.addView(statusView)
        page.addView(label("Host phone IP address", 16f, true).apply {
            setPadding(0, 24, 0, 6)
        })
        addressInput = EditText(this).apply {
            hint = "Example: 192.168.1.20"
            setSingleLine(true)
            setTextColor(0xFFF2F5FA.toInt())
            setHintTextColor(0xFF718096.toInt())
        }
        page.addView(addressInput, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        page.addView(Button(this).apply {
            text = "Connect to AndroidVR Host"
            setOnClickListener { connectToHost() }
        })
        page.addView(Button(this).apply {
            text = "Connect video preview (2D)"
            setOnClickListener { connectMediaPreview() }
        })
        page.addView(Button(this).apply {
            text = "Stop video receiver"
            setOnClickListener { stopMediaReceiver() }
        })
        page.addView(Button(this).apply {
            text = "Start immersive OpenXR"
            setOnClickListener { startImmersiveSession() }
        })
        page.addView(Button(this).apply {
            text = "Stop immersive OpenXR"
            setOnClickListener { stopImmersiveSession() }
        })
        page.addView(label("Packed stereo video preview", 16f, true).apply {
            setPadding(0, 20, 0, 8)
        })
        mediaSurfaceView = SurfaceView(this)
        page.addView(mediaSurfaceView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 480
        ))
        page.addView(Button(this).apply {
            text = "Probe Quest OpenXR Runtime"
            setOnClickListener {
                setStatus("Checking OpenXR loader and runtime…")
                executor.execute {
                    val result = try {
                        OpenXrProbe.probe(this@QuestClientActivity)
                    } catch (e: Exception) {
                        "OpenXR probe failed: ${e.message ?: "unknown error"}"
                    }
                    setStatus(result)
                }
            }
        })
        page.addView(Button(this).apply {
            text = "Disconnect"
            setOnClickListener { disconnect() }
        })
        page.addView(label(
            "Control: TCP 47777 · Video: TCP 47778 · Tracking: TCP 47779\n" +
                "Immersive renderer: OpenXR GLES stereo swapchains · tracking: head + hands",
            14f
        ).apply {
            setTextColor(0xFFB8C4D3.toInt())
            setPadding(0, 24, 0, 0)
        })
        setContentView(ScrollView(this).apply { addView(page) })
    }

    private fun connectToHost() {
        val host = addressInput.text.toString().trim()
        if (host.isBlank()) {
            setStatus("Enter the phone's local IP address.")
            return
        }
        if (connected) return
        setStatus("Connecting to $host:$PORT…")
        executor.execute {
            try {
                val connection = Socket()
                socket = connection
                connection.connect(InetSocketAddress(host, PORT), 5_000)
                connection.soTimeout = 15_000
                val input = BufferedReader(InputStreamReader(connection.getInputStream(), Charsets.UTF_8))
                val output = BufferedWriter(OutputStreamWriter(connection.getOutputStream(), Charsets.UTF_8))

                val helloLine = input.readLine() ?: error("Host closed during handshake")
                val hello = JSONObject(helloLine)
                require(hello.optString("type") == "hello") { "Unexpected host handshake" }
                require(hello.optInt("protocol_major", -1) == 1) { "Protocol major version mismatch" }

                send(output, JSONObject()
                    .put("type", "hello_ack")
                    .put("protocol_major", 1)
                    .put("protocol_minor", 0)
                    .put("client_name", "Meta Quest Client")
                    .put("capabilities", org.json.JSONArray()
                        .put("pose_6dof").put("touch_input").put("hand_tracking").put("haptics")
                        .put("h264_side_by_side").put("openxr_gles")))

                val readyLine = input.readLine() ?: error("Host did not confirm session")
                val ready = JSONObject(readyLine)
                require(ready.optString("type") == "session_ready") { "Session was not accepted" }
                connected = true
                runOnUiThread { setStatus("CONNECTED · control channel active") }

                while (connected && !connection.isClosed) {
                    val line = input.readLine() ?: break
                    val message = JSONObject(line)
                    when (message.optString("type")) {
                        "ping" -> {
                            val questReceiveNs = SystemClock.elapsedRealtimeNanos()
                            send(output, JSONObject()
                                .put("type", "pong")
                                .put("timestamp_ms", message.optLong("timestamp_ms"))
                                .put("host_send_ns", message.optLong("host_send_ns"))
                                .put("quest_receive_ns", questReceiveNs)
                                .put("quest_send_ns", SystemClock.elapsedRealtimeNanos()))
                        }
                        "stop_stream" -> setStatus("Host stopped the stream.")
                        "haptic" -> handleHapticControl(message)
                    }
                }
                if (connected) setStatus("Host connection closed.")
            } catch (e: Exception) {
                setStatus("Connection failed: ${e.message ?: "unknown error"}")
            } finally {
                connected = false
                try { socket?.close() } catch (_: Exception) {}
                socket = null
            }
        }
    }

    private fun connectMediaPreview() {
        val host = addressInput.text.toString().trim()
        if (host.isBlank()) {
            setStatus("Enter the phone's local IP address first.")
            return
        }
        if (mediaRunning) {
            setStatus("A media receiver is already active.")
            return
        }
        val surface = mediaSurfaceView.holder.surface
        if (!surface.isValid) {
            setStatus("Video preview surface is not ready yet.")
            return
        }
        val client = MediaTcpClient()
        mediaClient = client
        val generation = mediaGeneration.incrementAndGet()
        mediaRunning = true
        setStatus("Connecting to media preview at $host:$MEDIA_PORT…")
        mediaExecutor.execute {
            var decoder: H264SurfaceDecoder? = null
            var decoderWidth = 0
            var decoderHeight = 0
            try {
                client.readLoop(host, MEDIA_PORT) { frame ->
                    if (decoder == null || decoderWidth != frame.width || decoderHeight != frame.height) {
                        decoder?.stop()
                        val replacement = H264SurfaceDecoder(
                            frame.width, frame.height, mediaSurfaceView.holder.surface
                        )
                        replacement.start()
                        decoder = replacement
                        decoderWidth = frame.width
                        decoderHeight = frame.height
                    }
                    val active = checkNotNull(decoder)
                    if (!active.queueAccessUnit(frame)) {
                        Thread.sleep(2)
                        active.queueAccessUnit(frame)
                    }
                    active.renderAvailable()
                }
            } catch (e: Exception) {
                if (mediaRunning && generation == mediaGeneration.get()) {
                    setStatus("Media preview stopped: ${e.message ?: "connection error"}")
                }
            } finally {
                decoder?.stop()
                if (generation == mediaGeneration.get()) mediaRunning = false
                if (mediaClient === client) mediaClient = null
            }
        }
    }

    private fun stopMediaReceiver() {
        mediaGeneration.incrementAndGet()
        mediaRunning = false
        mediaClient?.close()
        mediaClient = null
        setStatus("Video receiver stop requested.")
    }

    private fun startImmersiveSession() {
        val host = addressInput.text.toString().trim()
        if (!usbTunnelConnected && host.isBlank()) {
            setStatus("Enter the phone's IP address, or connect the USB tunnel first.")
            return
        }
        if (mediaRunning) {
            setStatus("Stop the 2D video preview before starting immersive video.")
            return
        }
        applyImmersiveUi()
        setStatus("Starting OpenXR immersive session…")
        executor.execute {
            try {
                val result = OpenXrProbe.startSession(this@QuestClientActivity, host)
                setStatus(result)
            } catch (error: Exception) {
                setStatus("Could not start OpenXR: ${error.message ?: error.javaClass.simpleName}")
            }
        }
    }

    private fun stopImmersiveSession() {
        executor.execute {
            try {
                OpenXrProbe.stopSession()
                setStatus("OpenXR stop requested.")
            } catch (error: Exception) {
                setStatus("OpenXR stop error: ${error.message ?: error.javaClass.simpleName}")
            }
        }
    }

    /** Called from the OpenXR render thread while its EGL context is current. */
    @Synchronized
    fun onOpenXrVideoSurfaceCreated(textureId: Int): Surface {
        openXrSessionActive = true
        xrVideoPackedStereo = true
        xrVideoWidth = VIDEO_WIDTH
        xrVideoHeight = VIDEO_HEIGHT
        xrFrameAvailable.set(false)
        try { xrDecoder?.stop() } catch (_: Exception) {}
        xrDecoder = null
        xrDecoderWidth = 0
        xrDecoderHeight = 0
        val texture = SurfaceTexture(textureId)
        texture.setDefaultBufferSize(VIDEO_WIDTH, VIDEO_HEIGHT)
        texture.setOnFrameAvailableListener(
            { xrFrameAvailable.set(true) },
            Handler(Looper.getMainLooper())
        )
        val surface = Surface(texture)
        xrSurfaceTexture = texture
        xrVideoSurface = surface
        startOpenXrMediaReceiver(surface)
        return surface
    }

    private fun startOpenXrMediaReceiver(surface: Surface) {
        val host = addressInput.text.toString().trim()
        if (host.isBlank() || mediaRunning) return
        val generation = mediaGeneration.incrementAndGet()
        mediaRunning = true
        mediaExecutor.execute {
            while (mediaRunning && generation == mediaGeneration.get() && !Thread.currentThread().isInterrupted) {
                val client = MediaTcpClient()
                mediaClient = client
                var decoder: H264SurfaceDecoder? = xrDecoder
                var decoderWidth = xrDecoderWidth
                var decoderHeight = xrDecoderHeight
                try {
                    client.readLoop(host, MEDIA_PORT) { frame ->
                        synchronized(this@QuestClientActivity) {
                            val usbVideoFresh = usbTunnelConnected &&
                                SystemClock.elapsedRealtime() - lastUsbVideoAtMs < USB_VIDEO_FAILOVER_MS
                            if (usbVideoFresh) return@synchronized
                            xrVideoPackedStereo = frame.packedStereo
                            xrVideoWidth = frame.width
                            xrVideoHeight = frame.height
                            if (decoder == null || decoderWidth != frame.width || decoderHeight != frame.height) {
                                decoder?.stop()
                                val replacement = H264SurfaceDecoder(frame.width, frame.height, surface)
                                xrSurfaceTexture?.setDefaultBufferSize(frame.width, frame.height)
                                replacement.start()
                                decoder = replacement
                                decoderWidth = frame.width
                                decoderHeight = frame.height
                                xrDecoder = replacement
                                xrDecoderWidth = frame.width
                                xrDecoderHeight = frame.height
                            }
                            val active = checkNotNull(decoder)
                            if (!active.queueAccessUnit(frame)) {
                                Thread.sleep(2)
                                active.queueAccessUnit(frame)
                            }
                            active.renderAvailable()
                        }
                    }
                } catch (error: Exception) {
                    if (mediaRunning && generation == mediaGeneration.get()) {
                        setStatus("Immersive media receiver: " +
                            (error.message ?: "disconnected") + " · retrying")
                    }
                } finally {
                    synchronized(this@QuestClientActivity) {
                        val usbVideoFresh = usbTunnelConnected &&
                            SystemClock.elapsedRealtime() - lastUsbVideoAtMs < USB_VIDEO_FAILOVER_MS
                        if (!usbVideoFresh) {
                            decoder?.stop()
                            if (xrDecoder === decoder) {
                                xrDecoder = null
                                xrDecoderWidth = 0
                                xrDecoderHeight = 0
                            }
                        }
                    }
                    if (mediaClient === client) mediaClient = null
                }
                if (mediaRunning && generation == mediaGeneration.get()) {
                    try { Thread.sleep(1_000) } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    }
                }
            }
            if (generation == mediaGeneration.get()) mediaRunning = false
        }
    }

    fun isOpenXrPackedStereo(): Boolean = xrVideoPackedStereo

    fun getOpenXrVideoAspect(): Float {
        val height = xrVideoHeight.coerceAtLeast(1)
        val width = if (xrVideoPackedStereo) (xrVideoWidth / 2).coerceAtLeast(1) else xrVideoWidth.coerceAtLeast(1)
        return width.toFloat() / height.toFloat()
    }

    /** Invoked on the OpenXR render thread; updates the GL external texture. */
    fun updateOpenXrVideoTexture(): FloatArray? {
        val texture = xrSurfaceTexture ?: return null
        if (!xrFrameAvailable.getAndSet(false)) return null
        return try {
            texture.updateTexImage()
            FloatArray(16).also { texture.getTransformMatrix(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun handleUsbControlMessage(message: String) {
        try {
            val control = JSONObject(message)
            when (control.optString("type")) {
                "hello" -> {
                    if (control.optInt("protocol_major", -1) == 1) {
                        val capabilities = JSONArray()
                            .put("openxr")
                            .put("h264")
                            .put("packed_sbs")
                            .put("head_pose")
                            .put("touch_controllers")
                            .put("hand_tracking")
                            .put("haptics")
                        usbTunnelServer?.sendControl(
                            JSONObject()
                                .put("type", "hello_ack")
                                .put("protocol_major", 1)
                                .put("capabilities", capabilities)
                                .toString()
                        )
                        setStatus("USB control channel ready.")
                    } else {
                        usbTunnelServer?.sendControl(
                            JSONObject().put("type", "error").put("message", "Protocol version mismatch").toString()
                        )
                    }
                }
                "clock_ping" -> {
                    val questReceiveNs = SystemClock.elapsedRealtimeNanos()
                    usbTunnelServer?.sendControl(
                        JSONObject()
                            .put("type", "clock_pong")
                            .put("host_send_ns", control.optLong("host_send_ns"))
                            .put("quest_receive_ns", questReceiveNs)
                            .put("quest_send_ns", SystemClock.elapsedRealtimeNanos())
                            .toString()
                    )
                }
                "ping" -> usbTunnelServer?.sendControl(
                    JSONObject().put("type", "pong").put("nonce", control.optLong("nonce")).toString()
                )
                "session_start" -> setStatus("USB control request received; start OpenXR from the Quest client.")
                "haptic" -> handleHapticControl(control)
                else -> setStatus("USB control message received: " + control.optString("type"))
            }
        } catch (error: Exception) {
            setStatus("Invalid USB control message: " + (error.message ?: "parse error"))
        }
    }

    @Synchronized
    private fun handleUsbVideoPacket(packet: ByteArray) {
        try {
            val frame = MediaTcpClient.decodePacket(packet)
            lastUsbVideoAtMs = SystemClock.elapsedRealtime()
            xrVideoPackedStereo = frame.packedStereo
            xrVideoWidth = frame.width
            xrVideoHeight = frame.height
            val surface = xrVideoSurface ?: mediaSurfaceView.holder.surface
            if (!surface.isValid) return
            var decoder = xrDecoder
            if (decoder == null || xrDecoderWidth != frame.width || xrDecoderHeight != frame.height) {
                decoder?.stop()
                decoder = H264SurfaceDecoder(frame.width, frame.height, surface)
                if (xrVideoSurface != null) xrSurfaceTexture?.setDefaultBufferSize(frame.width, frame.height)
                decoder.start()
                xrDecoder = decoder
                xrDecoderWidth = frame.width
                xrDecoderHeight = frame.height
            }
            if (decoder.queueAccessUnit(frame)) decoder.renderAvailable()
        } catch (error: Exception) {
            setStatus("USB video packet error: " + (error.message ?: "invalid packet"))
        }
    }

    private fun handleHapticControl(control: JSONObject) {
        val hand = control.optString("hand")
        val amplitude = control.optDouble("amplitude", -1.0).toFloat()
        val durationNs = control.optLong("duration_ns", 0L)
        val frequencyHz = control.optDouble("frequency_hz", 0.0).toFloat()
        val applied = runCatching {
            OpenXrProbe.applyHaptic(hand, amplitude, durationNs, frequencyHz)
        }.getOrDefault(false)
        setStatus(if (applied) "Haptic pulse sent to $hand controller."
            else "Haptic request ignored: OpenXR session or controller is not ready.")
    }

    fun onNativeTrackingSample(json: String) {
        if (usbTunnelConnected) usbTunnelServer?.sendTracking(json)
    }

    fun onNativeStatus(message: String) {
        if (message.startsWith("OpenXR session created")) {
            usbTunnelServer?.sendControl(
                JSONObject()
                    .put("type", "session_ready")
                    .put("runtime", "openxr")
                    .put("tracking", true)
                    .toString()
            )
        }
        setStatus(message)
    }

    /** Called after the native OpenXR thread has released its EGL context. */
    fun onOpenXrSessionStopped() {
        usbTunnelServer?.sendControl(
            JSONObject().put("type", "session_stopped").put("runtime", "openxr").toString()
        )
        openXrSessionActive = false
        mediaGeneration.incrementAndGet()
        mediaRunning = false
        mediaClient?.close()
        mediaClient = null
        var oldSurface: Surface? = null
        var oldTexture: SurfaceTexture? = null
        synchronized(this) {
            try { xrDecoder?.stop() } catch (_: Exception) {}
            xrDecoder = null
            xrDecoderWidth = 0
            xrDecoderHeight = 0
            oldSurface = xrVideoSurface
            oldTexture = xrSurfaceTexture
            xrVideoSurface = null
            xrSurfaceTexture = null
        }
        xrFrameAvailable.set(false)
        val releaseSurfaces = {
            try { oldSurface?.release() } catch (_: Exception) {}
            try { oldTexture?.release() } catch (_: Exception) {}
        }
        try {
            mediaExecutor.execute { releaseSurfaces() }
        } catch (_: Exception) {
            releaseSurfaces()
        }
        setStatus("OpenXR session stopped.")
    }

    private fun send(output: BufferedWriter, message: JSONObject) {
        output.write(message.toString())
        output.newLine()
        output.flush()
    }

    private fun disconnect() {
        connected = false
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        mediaGeneration.incrementAndGet()
        mediaRunning = false
        mediaClient?.close()
        mediaClient = null
        try { OpenXrProbe.stopSession() } catch (_: Exception) {}
        setStatus("Disconnected.")
    }

    private fun setStatus(message: String) {
        runOnUiThread { statusView.text = "STATUS: $message" }
    }

    override fun onDestroy() {
        disconnect()
        usbTunnelServer?.stop()
        usbTunnelServer = null
        executor.shutdownNow()
        mediaExecutor.shutdownNow()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
    }

    companion object {
        private const val PORT = 47777
        private const val MEDIA_PORT = 47778
        private const val USB_VIDEO_FAILOVER_MS = 500L
        private const val VIDEO_WIDTH = 1280
        private const val VIDEO_HEIGHT = 720
    }
}

package com.androidvrhost

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import com.flyfishxu.kadb.usb.KadbUsb
import com.flyfishxu.kadb.cert.KadbCert
import com.flyfishxu.kadb.cert.OkioFilePrivateKeyStore
import okio.Path.Companion.toPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import android.os.Bundle
import android.media.MediaCodec
import org.json.JSONObject
import org.json.JSONArray
import android.graphics.Typeface
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.androidvrhost.core.SessionState
import com.androidvrhost.transport.TransportKind
import com.androidvrhost.transport.UsbDiagnostics
import com.androidvrhost.transport.WifiHostServer
import com.androidvrhost.transport.TrackingTcpServer
import com.androidvrhost.media.MediaTcpServer
import com.androidvrhost.media.PhoneMediaPipeline
import com.androidvrhost.media.StereoTestPatternRenderer
import com.androidvrhost.media.UsbTunnelClient
import com.androidvrhost.media.EncodedAccessUnit
import com.androidvrhost.media.PcFrameIngressServer
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var transportSpinner: Spinner
    private var session = SessionState()
    @Volatile private var wifiControlConnected = false
    private var wifiServer: WifiHostServer? = null
    private var trackingServer: TrackingTcpServer? = null
    private var mediaServer: MediaTcpServer? = null
    private var pcFrameIngressServer: PcFrameIngressServer? = null
    private var mediaPipeline: PhoneMediaPipeline? = null
    @Volatile private var cachedUsbCodecConfig: EncodedAccessUnit? = null
    @Volatile private var lastUsbTrackingUiUpdateMs = 0L
    private var testPatternRenderer: StereoTestPatternRenderer? = null
    @Volatile private var usbTunnelClient: UsbTunnelClient? = null
    @Volatile private var adbSession: AutoCloseable? = null
    @Volatile private var adbIdentityConfigured = false
    @Volatile private var usbTunnelRunning = false
    private var usbAdbThread: Thread? = null
    private val usbPermissionAction by lazy { "$packageName.USB_PERMISSION" }
    private var usbReceiverRegistered = false
    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != usbPermissionAction) return
            val device = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            if (device == null) {
                lastMessage = "USB permission response did not include a device."
                refresh()
            } else if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                probeUsbAdb(device)
            } else {
                lastMessage = "USB permission denied. Allow AndroidVR Host to access the Quest."
                refresh()
            }
        }
    }

    private var lastMessage = "Start the Wi-Fi listener, then connect from AndroidVR Client on Quest."

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter(usbPermissionAction)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbPermissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(usbPermissionReceiver, filter)
        }
        usbReceiverRegistered = true
        render()
    }

    private fun render() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 40, 32, 32)
            setBackgroundColor(0xFF10151D.toInt())
        }
        fun text(value: String, size: Float, bold: Boolean = false) = TextView(this).apply {
            this.text = value
            textSize = size
            setTextColor(0xFFF2F5FA.toInt())
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

        page.addView(text("AndroidVR Host", 28f, true))
        page.addView(text("Phone-powered VR host · v0.5.0", 14f).apply {
            setTextColor(0xFF9EADBF.toInt())
            setPadding(0, 6, 0, 24)
        })
        status = text("HEADSET: NOT CONNECTED", 18f, true)
        page.addView(status)
        details = text(statusText(), 14f).apply {
            setTextColor(0xFFB8C4D3.toInt())
            setPadding(0, 12, 0, 22)
        }
        page.addView(details)

        page.addView(text("Connection", 20f, true))
        transportSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item, listOf("Wi-Fi listeners (USB independent)", "USB diagnostics"))
        }
        page.addView(transportSpinner)
        page.addView(Button(this).apply {
            text = "Start selected transport"
            setOnClickListener { startSelectedTransport() }
        })
        page.addView(Button(this).apply {
            text = "Connect Quest over USB (ADB)"
            setOnClickListener { startUsbAdbConnection() }
        })
        page.addView(Button(this).apply {
            text = "Start PC runtime bridge"
            setOnClickListener { startPcRuntimeBridge() }
        })
        page.addView(Button(this).apply {
            text = "Stop PC runtime bridge"
            setOnClickListener { stopPcRuntimeBridge() }
        })
        page.addView(Button(this).apply {
            text = "Start stereo test stream"
            setOnClickListener { startStereoTestStream() }
        })
        page.addView(Button(this).apply {
            text = "Stop stereo test stream"
            setOnClickListener { stopStereoTestStream() }
        })
        page.addView(Button(this).apply {
            text = "Stop host"
            setOnClickListener {
                stopStereoTestStream()
                stopPcRuntimeBridge()
                stopUsbTunnel()
                wifiServer?.stop()
                wifiServer = null
                wifiControlConnected = false
                trackingServer?.stop()
                trackingServer = null
                mediaServer?.stop()
                mediaServer = null
                session = session.copy(state = SessionState.State.IDLE)
                lastMessage = "Host stopped."
                refresh()
            }
        })

        page.addView(text("Quest connection instructions", 20f, true).apply {
            setPadding(0, 24, 0, 8)
        })
        page.addView(text(
            "Wi-Fi: put the phone and Quest on the same network, start the listener, " +
                "then enter the phone IP and port 47777 in AndroidVR Client. For video, also tap " +
                "Start stereo test stream here, then use the 2D preview or immersive OpenXR on Quest.\n\n" +
                "PC: start PC runtime bridge on the phone, then connect a Windows AVRM client to the phone's TCP 47780 ingress. " +
                "The PC-side SDK capture adapters are separate components.\n\n" +
                "USB: open AndroidVR Client on Quest first, keep the phone as USB host, connect the Quest " +
                "as the downstream device, enable Quest Developer Mode and USB debugging, then tap Connect Quest over USB " +
                "and approve the phone USB permission plus the Quest debugging prompt. Keep this app open.",
            14f
        ).apply { setTextColor(0xFFB8C4D3.toInt()) })

        page.addView(text("Compatibility modules", 20f, true).apply {
            setPadding(0, 24, 0, 8)
        })
        page.addView(text(
            "OpenXR: immersive GLES session, stereo swapchains and video texture path implemented; device verification pending\n" +
                "OpenVR: compatibility adapter remains future work\nOculus PC API: compatibility adapter remains future work\n" +
                "PC source: H.264 ingress on TCP 47780 accepts OpenXR/OpenVR/Oculus-PC bridge clients; API capture adapters remain future work\n" +
                "H.264: Wi-Fi and ADB USB tunnel media paths implemented; synthetic chart is the built-in source\n" +
                "Tracking: head pose, Touch controller actions and hand-joint samples forwarded to phone; device verification pending",
            14f
        ).apply { setTextColor(0xFFB8C4D3.toInt()) })

        page.addView(text("Diagnostics", 20f, true).apply {
            setPadding(0, 24, 0, 8)
        })
        setContentView(ScrollView(this).apply { addView(page) })
        refresh()
    }

    private fun startUsbAdbConnection() {
        val manager = getSystemService(UsbManager::class.java)
        val device = manager.deviceList.values.firstOrNull(::hasAdbInterface)
        if (device == null) {
            lastMessage = "No ADB USB interface found. Check the hub/cable, Quest Developer Mode, " +
                "USB debugging, and whether the Quest is exposing its ADB interface."
            refresh()
            return
        }
        if (!manager.hasPermission(device)) {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val permissionIntent = PendingIntent.getBroadcast(
                this, 4107, Intent(usbPermissionAction).setPackage(packageName), flags
            )
            manager.requestPermission(device, permissionIntent)
            lastMessage = "Waiting for phone USB permission. Approve it, then approve the separate " +
                "Allow USB debugging prompt inside Quest."
            refresh()
            return
        }
        probeUsbAdb(device)
    }

    private fun hasAdbInterface(device: UsbDevice): Boolean {
        for (index in 0 until device.interfaceCount) {
            val usbInterface = device.getInterface(index)
            if (usbInterface.interfaceClass == 0xFF &&
                usbInterface.interfaceSubclass == 0x42 &&
                usbInterface.interfaceProtocol == 0x01) return true
        }
        return false
    }

    private fun probeUsbAdb(device: UsbDevice) {
        if (usbTunnelRunning) {
            lastMessage = "ADB USB tunnel is already running."
            refresh()
            return
        }
        usbTunnelRunning = true
        lastMessage = "ADB USB interface found. Authenticating and forwarding the Quest tunnel…"
        refresh()
        Thread({
            val result = runCatching {
                runBlocking(Dispatchers.IO) {
                    synchronized(this@MainActivity) {
                        if (!adbIdentityConfigured) {
                            KadbCert.configure(
                                OkioFilePrivateKeyStore(filesDir.resolve("androidvr-adbkey.pem").absolutePath.toPath())
                            )
                            KadbCert.ensureReady()
                            adbIdentityConfigured = true
                        }
                    }
                    val adb = KadbUsb.create(applicationContext, device)
                    adbSession = adb
                    try {
                        val response = adb.shell("echo ANDROIDVR_USB_OK; getprop ro.product.model")
                        check(response.exitCode == 0) {
                            "ADB shell failed (${response.exitCode}): ${response.output}"
                        }
                        val forward = adb.tcpForward(
                            hostPort = UsbTunnelClient.DEFAULT_PORT,
                            targetPort = UsbTunnelClient.DEFAULT_PORT
                        )
                        try {
                            val tunnel = UsbTunnelClient(
                                onTracking = { sample ->
                                    pcFrameIngressServer?.sendTracking(sample)
                                    val now = System.currentTimeMillis()
                                    if (now - lastUsbTrackingUiUpdateMs >= 1_000L) {
                                        lastUsbTrackingUiUpdateMs = now
                                        runOnUiThread {
                                            lastMessage = "USB tracking sample received (" + sample.length + " bytes)."
                                            refresh()
                                        }
                                    }
                                },
                                onControl = { message ->
                                    runOnUiThread {
                                        val control = runCatching { JSONObject(message) }.getOrNull()
                                        lastMessage = when (control?.optString("type")) {
                                            "hello_ack" -> "USB control channel ready; Quest capabilities received."
                                            "session_ready" -> "Quest OpenXR session is active over USB."
                                            "session_stopped" -> "Quest OpenXR session stopped."
                                            "pong" -> "USB control heartbeat received."
                                            else -> "USB control: " + (control?.optString("type") ?: "invalid message")
                                        }
                                        refresh()
                                    }
                                },
                                onStatus = { message ->
                                    val disconnected = message.startsWith("USB tunnel receiver stopped") ||
                                        message.startsWith("USB tunnel send failed")
                                    if (disconnected) usbTunnelRunning = false
                                    runOnUiThread {
                                        if (disconnected) {
                                            usbTunnelClient = null
                                            cachedUsbCodecConfig?.let { config ->
                                                mediaServer?.sendCodecConfig(config.bytes, TEST_WIDTH, TEST_HEIGHT)
                                            }
                                            if (session.transport == TransportKind.USB) {
                                                session = session.copy(
                                                    transport = if (wifiControlConnected) TransportKind.WIFI else TransportKind.USB,
                                                    state = if (wifiControlConnected) SessionState.State.CONNECTED
                                                        else SessionState.State.DISCONNECTED
                                                )
                                            }
                                        }
                                        lastMessage = message
                                        refresh()
                                    }
                                }
                            )
                            tunnel.connect()
                            tunnel.sendControl(
                                JSONObject()
                                    .put("type", "hello")
                                    .put("protocol_major", 1)
                                    .put("client", "AndroidVR Host")
                                    .put("capabilities", JSONArray()
                                        .put("h264")
                                        .put("packed_sbs")
                                        .put("head_pose")
                                        .put("touch_controllers")
                                        .put("hand_tracking"))
                                    .toString()
                            )
                            cachedUsbCodecConfig?.let { config ->
                                tunnel.sendVideo(config, TEST_WIDTH, TEST_HEIGHT, 0L)
                            }
                            usbTunnelClient = tunnel
                            runOnUiThread {
                                session = session.copy(
                                    transport = TransportKind.USB,
                                    state = SessionState.State.CONNECTED
                                )
                                mediaPipeline?.requestKeyFrame()
                                pcFrameIngressServer?.sendControl(JSONObject().put("type", "request_keyframe").toString())
                                lastMessage = "ADB authenticated and USB tunnel connected. " +
                                    "Start the stereo test stream to send H.264 to Quest."
                                refresh()
                            }
                            var pingNonce = 1L
                            var lastPingAt = 0L
                            while (usbTunnelRunning && !Thread.currentThread().isInterrupted) {
                                val now = System.currentTimeMillis()
                                if (now - lastPingAt >= 5_000L) {
                                    tunnel.sendControl(
                                        JSONObject().put("type", "ping").put("nonce", pingNonce++).toString()
                                    )
                                    lastPingAt = now
                                }
                                Thread.sleep(250)
                            }
                            tunnel.close()
                            if (usbTunnelClient === tunnel) usbTunnelClient = null
                        } finally {
                            forward.close()
                        }
                        response.output.trim().ifBlank { "ADB shell connected." }
                    } finally {
                        adbSession = null
                        adb.close()
                    }
                }
            }
            runOnUiThread {
                usbTunnelRunning = false
                if (session.transport == TransportKind.USB) {
                    session = session.copy(
                        transport = if (wifiControlConnected) TransportKind.WIFI else TransportKind.USB,
                        state = if (wifiControlConnected) SessionState.State.CONNECTED
                            else SessionState.State.DISCONNECTED
                    )
                }
                lastMessage = result.fold(
                    onSuccess = { "ADB USB tunnel closed. Quest response: $it" },
                    onFailure = { "ADB USB tunnel failed: ${it.message ?: it.javaClass.simpleName}" }
                )
                refresh()
            }
        }, "AndroidVR-USB-ADB-Tunnel").apply {
            isDaemon = true
            usbAdbThread = this
            start()
        }
    }

    private fun startPcRuntimeBridge() {
        if (pcFrameIngressServer?.isRunning == true) {
            lastMessage = "PC runtime bridge is already listening on TCP 47780."
            refresh()
            return
        }
        pcFrameIngressServer?.stop()
        pcFrameIngressServer = null
        stopStereoTestStream()
        if (mediaServer == null) {
            mediaServer = MediaTcpServer { message ->
                runOnUiThread {
                    if (message.startsWith("Media receiver connected")) {
                        mediaPipeline?.requestKeyFrame()
                        pcFrameIngressServer?.sendControl(JSONObject().put("type", "request_keyframe").toString())
                    }
                    lastMessage = message
                    refresh()
                }
            }.also { it.start() }
        }
        else if (mediaServer?.isRunning == false) mediaServer?.start()
        if (trackingServer?.isRunning != true) {
            trackingServer?.stop()
            trackingServer = TrackingTcpServer(
                onSample = { sample -> pcFrameIngressServer?.sendTracking(sample) }
            ) { message ->
                runOnUiThread { lastMessage = message; refresh() }
            }.also { it.start() }
        }
        pcFrameIngressServer = PcFrameIngressServer(
            onFrame = { unit, width, height, frameId ->
                if ((unit.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    cachedUsbCodecConfig = unit
                    if (usbTunnelClient == null) mediaServer?.sendCodecConfig(unit.bytes, width, height)
                } else if (usbTunnelClient == null) {
                    mediaServer?.sendFrame(unit, width, height, frameId)
                }
                usbTunnelClient?.sendVideo(unit, width, height, frameId)
            },
            onStatus = { message ->
                runOnUiThread { lastMessage = message; refresh() }
            }
        ).also { it.start() }
        lastMessage = "PC runtime H.264 ingress listening on TCP 47780. Connect a PC bridge using backend openxr, openvr or oculus_pc."
        refresh()
    }

    private fun stopPcRuntimeBridge() {
        pcFrameIngressServer?.stop()
        pcFrameIngressServer = null
        if (wifiServer == null) {
            trackingServer?.stop()
            trackingServer = null
        }
    }

    private fun startStereoTestStream() {
        if (pcFrameIngressServer != null) {
            lastMessage = "Stop the PC runtime bridge before starting the synthetic test chart."
            refresh()
            return
        }
        if (testPatternRenderer != null) {
            lastMessage = "Stereo test stream is already running."
            refresh()
            return
        }
        if (mediaServer == null) {
            mediaServer = MediaTcpServer { message ->
                runOnUiThread {
                    if (message.startsWith("Media receiver connected")) {
                        mediaPipeline?.requestKeyFrame()
                        pcFrameIngressServer?.sendControl(JSONObject().put("type", "request_keyframe").toString())
                    }
                    lastMessage = message
                    refresh()
                }
            }.also { it.start() }
        }
        else if (mediaServer?.isRunning == false) mediaServer?.start()
        try {
            val pipeline = PhoneMediaPipeline(
                mediaServer = checkNotNull(mediaServer),
                width = TEST_WIDTH,
                height = TEST_HEIGHT,
                bitRate = 8_000_000,
                frameRate = 60,
                onError = { message ->
                    runOnUiThread { lastMessage = "H.264 pipeline error: $message"; refresh() }
                },
                onEncodedAccessUnit = { unit, width, height, frameId ->
                    if ((unit.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        cachedUsbCodecConfig = unit
                    }
                    usbTunnelClient?.sendVideo(unit, width, height, frameId)
                },
                sendToWifi = { usbTunnelClient == null }
            )
            val encoderSurface = pipeline.start()
            val renderer = StereoTestPatternRenderer(
                encoderSurface, TEST_WIDTH, TEST_HEIGHT,
                onError = { message ->
                    runOnUiThread { lastMessage = "Stereo renderer error: $message"; refresh() }
                }
            )
            mediaPipeline = pipeline
            testPatternRenderer = renderer
            renderer.start()
            val route = if (usbTunnelClient != null) "ADB USB tunnel" else "Wi-Fi port 47778"
            lastMessage = "Packed side-by-side H.264 test pattern is running at ${TEST_WIDTH}x${TEST_HEIGHT}. " +
                "Sending video through $route."
        } catch (error: Exception) {
            stopStereoTestStream()
            lastMessage = "Unable to start stereo test stream: ${error.message ?: error.javaClass.simpleName}"
        }
        refresh()
    }

    private fun stopStereoTestStream() {
        testPatternRenderer?.stop()
        testPatternRenderer = null
        mediaPipeline?.stop()
        mediaPipeline = null
    }

    private fun stopUsbTunnel() {
        usbTunnelRunning = false
        usbTunnelClient?.close()
        usbTunnelClient = null
        cachedUsbCodecConfig?.let { config ->
            mediaServer?.sendCodecConfig(config.bytes, TEST_WIDTH, TEST_HEIGHT)
        }
        if (session.transport == TransportKind.USB) {
            session = session.copy(
                transport = if (wifiControlConnected) TransportKind.WIFI else TransportKind.USB,
                state = if (wifiControlConnected) SessionState.State.CONNECTED
                    else SessionState.State.DISCONNECTED
            )
        }
        try { adbSession?.close() } catch (_: Exception) {}
        adbSession = null
        usbAdbThread?.interrupt()
        usbAdbThread = null
    }

    private fun startSelectedTransport() {
        if (transportSpinner.selectedItemPosition == 0) {
            if (wifiServer?.isRunning == true && session.state != SessionState.State.ERROR) {
                lastMessage = "Wi-Fi listener is already running."
                refresh()
                return
            }
            wifiServer?.stop()
            wifiServer = null
            wifiControlConnected = false
            session = session.copy(
                transport = if (usbTunnelClient != null) TransportKind.USB else TransportKind.WIFI,
                state = if (usbTunnelClient != null) SessionState.State.CONNECTED
                    else SessionState.State.DISCOVERING
            )
            if (mediaServer == null) {
                mediaServer = MediaTcpServer { message ->
                    runOnUiThread {
                        if (message.startsWith("Media receiver connected")) {
                            mediaPipeline?.requestKeyFrame()
                            pcFrameIngressServer?.sendControl(JSONObject().put("type", "request_keyframe").toString())
                        }
                        lastMessage = message
                        refresh()
                    }
                }.also { it.start() }
            } else if (mediaServer?.isRunning == false) mediaServer?.start()
            trackingServer?.stop()
            trackingServer = TrackingTcpServer(
                onSample = { sample -> pcFrameIngressServer?.sendTracking(sample) }
            ) { message ->
                runOnUiThread { lastMessage = message; refresh() }
            }.also { it.start() }
            wifiServer = WifiHostServer { message ->
                runOnUiThread {
                    lastMessage = message
                    when {
                        message.startsWith("Connected to") -> wifiControlConnected = true
                        message.startsWith("Client disconnected") ||
                            message.startsWith("Wi-Fi host stopped") ||
                            message.startsWith("Wi-Fi host error") -> wifiControlConnected = false
                    }
                    session = session.copy(
                        transport = if (usbTunnelClient != null) TransportKind.USB
                            else if (wifiControlConnected) TransportKind.WIFI else session.transport,
                        state = when {
                            usbTunnelClient != null || wifiControlConnected -> SessionState.State.CONNECTED
                            message.startsWith("Wi-Fi host listening") -> SessionState.State.DISCOVERING
                            message.startsWith("Wi-Fi host error") -> SessionState.State.ERROR
                            message.startsWith("Wi-Fi host stopped") -> SessionState.State.IDLE
                            message.startsWith("Client disconnected") -> SessionState.State.DISCOVERING
                            else -> session.state
                        }
                    )
                    refresh()
                }
            }.also { it.start() }
            lastMessage = "Starting Wi-Fi listeners on TCP ports 47777 (control), 47778 (video), and 47779 (tracking)…"
            refresh()
        } else {
            stopStereoTestStream()
            stopPcRuntimeBridge()
            wifiServer?.stop()
            wifiServer = null
            trackingServer?.stop()
            trackingServer = null
            mediaServer?.stop()
            mediaServer = null
            wifiControlConnected = false
            session = session.copy(
                transport = TransportKind.USB,
                state = if (usbTunnelClient != null) SessionState.State.CONNECTED
                    else SessionState.State.DISCONNECTED
            )
            lastMessage = "USB descriptor diagnostics:\n" + UsbDiagnostics.describeAttachedDevices(this)
            refresh()
        }
    }

    private fun phoneIpv4Addresses(): String {
        return try {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            val addresses = interfaces.flatMap { Collections.list(it.inetAddresses) }
                .filterIsInstance<Inet4Address>()
                .filter { !it.isLoopbackAddress && it.isSiteLocalAddress }
                .map { it.hostAddress ?: "" }
                .filter { it.isNotBlank() }
            if (addresses.isEmpty()) "Not available" else addresses.joinToString()
        } catch (_: Exception) {
            "Unavailable"
        }
    }

    private fun statusText() =
        "Phone IP: ${phoneIpv4Addresses()}\nControl port: 47777\nMedia port: 47778\nTracking port: 47779\nPC source port: 47780\nUSB tunnel port: 47877\n" +
            "Transport: Not selected\nSession: IDLE"

    private fun refresh() {
        if (!::status.isInitialized || !::details.isInitialized) return
        val connected = wifiControlConnected || usbTunnelClient != null
        status.text = if (connected) "HEADSET: CONNECTED" else "HEADSET: NOT CONNECTED"
        val activeTransports = buildList {
            if (wifiServer?.isRunning == true) add("Wi-Fi")
            if (usbTunnelClient != null) add("USB")
            if (pcFrameIngressServer?.isRunning == true) add("PC bridge")
        }.joinToString(" + ").ifBlank { session.transport?.toString() ?: "Not selected" }
        details.text = "Phone IP: ${phoneIpv4Addresses()}\nControl port: 47777\nMedia port: 47778\nTracking port: 47779\nPC source port: 47780\nUSB tunnel port: 47877\n" +
            "Transport: $activeTransports\nSession: ${session.state}\n\n$lastMessage"
    }

    override fun onDestroy() {
        stopStereoTestStream()
        stopPcRuntimeBridge()
        stopUsbTunnel()
        wifiServer?.stop()
        wifiServer = null
        trackingServer?.stop()
        trackingServer = null
        mediaServer?.stop()
        mediaServer = null
        if (usbReceiverRegistered) {
            try { unregisterReceiver(usbPermissionReceiver) } catch (_: Exception) {}
            usbReceiverRegistered = false
        }
        super.onDestroy()
    }

    companion object {
        private const val TEST_WIDTH = 1280
        private const val TEST_HEIGHT = 720
    }
}

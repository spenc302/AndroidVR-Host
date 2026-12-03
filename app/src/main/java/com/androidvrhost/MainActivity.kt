package com.androidvrhost

import android.app.Activity
import android.app.PendingIntent
import android.media.projection.MediaProjectionManager
import android.view.Surface
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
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
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import android.text.Editable
import android.text.TextWatcher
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
import com.androidvrhost.runtime.IRuntimeSessionCallback
import com.androidvrhost.runtime.IScreenCaptureControl
import com.androidvrhost.runtime.ScreenCaptureService
import com.androidvrhost.runtime.IRuntimeSession
import com.androidvrhost.runtime.RuntimeSessionService
import com.androidvrhost.runtime.MonadoQuestBridge
import com.androidvrhost.apps.InstalledAndroidApp
import com.androidvrhost.apps.InstalledAppCatalog
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var transportSpinner: Spinner
    private var session = SessionState()
    private var runtimeSession: IRuntimeSession? = null
    private var monadoQuestBridge: MonadoQuestBridge? = null
    private var monadoOutputActive = false
    @Volatile private var latestClockOffsetNs: Long? = null
    @Volatile private var latestClockRoundTripNs: Long? = null
    private var runtimeServiceBound = false
    private lateinit var appSearch: EditText
    private lateinit var appLibraryContainer: LinearLayout
    private var installedApps: List<InstalledAndroidApp> = emptyList()
    private val screenCaptureConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            screenCaptureControl = IScreenCaptureControl.Stub.asInterface(service)
            val surface = pendingCaptureSurface
            if (surface == null) {
                lastMessage = "Screen capture encoder surface was lost."
                stopScreenCapture()
                refresh()
                return
            }
            runCatching {
                checkNotNull(screenCaptureControl).attachSurface(
                    surface, captureWidth, captureHeight, resources.displayMetrics.densityDpi
                )
                lastMessage = "Phone screen mirroring is active. Mono 2D content is shown to both Quest eyes."
            }.onFailure {
                lastMessage = "Unable to attach screen capture: ${it.message}"
                stopScreenCapture()
            }
            refresh()
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            screenCaptureControl = null
            lastMessage = "Screen capture service disconnected."
            stopScreenCapture()
            refresh()
        }
    }
    private val runtimeCallback = object : IRuntimeSessionCallback.Stub() {
        override fun onHapticRequest(hand: String, amplitude: Float, durationNs: Long, frequencyHz: Float) {
            sendHapticToQuest(hand, amplitude, durationNs, frequencyHz)
        }
    }
    private val runtimeServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            runtimeSession = IRuntimeSession.Stub.asInterface(service)
            runCatching { runtimeSession?.registerCallback(runtimeCallback) }
            latestClockOffsetNs?.let { offset ->
                latestClockRoundTripNs?.let { rtt -> runCatching { runtimeSession?.updateClockSync(offset, rtt) } }
            }
            lastMessage = "Android-native Binder runtime service connected."
            refresh()
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            runtimeSession = null
            lastMessage = "Runtime service disconnected."
            refresh()
        }
    }
    @Volatile private var wifiControlConnected = false
    private var wifiServer: WifiHostServer? = null
    private var trackingServer: TrackingTcpServer? = null
    private var mediaServer: MediaTcpServer? = null
    private var mediaPipeline: PhoneMediaPipeline? = null
    private var screenCaptureControl: IScreenCaptureControl? = null
    private var screenCaptureBound = false
    private var pendingCaptureSurface: Surface? = null
    private var captureWidth = 1280
    private var captureHeight = 720
    @Volatile private var cachedUsbPackedStereo = true
    @Volatile private var cachedUsbWidth = 1280
    @Volatile private var cachedUsbHeight = 720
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
        bindRuntimeSessionService()
        monadoQuestBridge = MonadoQuestBridge(this) { message ->
            runOnUiThread {
                lastMessage = message
                refresh()
            }
        }.also { it.bind() }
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
        page.addView(text("Phone-powered VR host · v0.6.0", 14f).apply {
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
                android.R.layout.simple_spinner_dropdown_item, listOf("Start Wi-Fi listeners", "Show USB diagnostics (Wi-Fi remains active)"))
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
            text = "Mirror phone screen to Quest"
            setOnClickListener { requestScreenCapture() }
        })
        page.addView(Button(this).apply {
            text = "Start stereo test stream"
            setOnClickListener { startStereoTestStream() }
        })
        page.addView(Button(this).apply {
            text = "Start Monado OpenXR output"
            setOnClickListener { startMonadoOutputStream() }
        })
        page.addView(Button(this).apply {
            text = "Stop video source (close XR app first)"
            setOnClickListener { stopStereoTestStream() }
        })
        page.addView(Button(this).apply {
            text = "Stop host"
            setOnClickListener {
                stopStereoTestStream()
                stopUsbTunnel()
                wifiServer?.stop()
                wifiServer = null
                wifiControlConnected = false
                trackingServer?.stop()
                trackingServer = null
                mediaServer?.stop()
                mediaServer = null
                runCatching { runtimeSession?.setApplicationState("idle") }
                stopRuntimeSessionService()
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
                "Mirror phone screen here for 2D, or start the stereo test chart; then use the Quest preview or immersive OpenXR.\n\n" +
                "USB: open AndroidVR Client on Quest first, keep the phone as USB host, connect the Quest " +
                "as the downstream device, enable Quest Developer Mode and USB debugging, then tap Connect Quest over USB " +
                "and approve the phone USB permission plus the Quest debugging prompt. Keep this app open.",
            14f
        ).apply { setTextColor(0xFFB8C4D3.toInt()) })

        page.addView(text("Phone game runtime", 20f, true).apply {
            setPadding(0, 24, 0, 8)
        })
        page.addView(text(
            "Execution: Android-native apps launch directly from the phone app library; no Winlator required for native apps\n" +
                "OpenXR runtime: Monado Android runtime base with Quest head pose, eye FOV/resolution and compositor-to-H.264 output bridge; build verification pending\n" +
                "Quest headset client: native OpenXR stereo presentation and tracking source implemented; device verification pending\n" +
                "Media: stereo test chart, consent-based mono screen mirror and Monado compositor output over USB/Wi-Fi\n" +
                "OpenVR and Oculus PC API bridges remain later compatibility targets; Windows apps are optional and separate",
            14f
        ).apply { setTextColor(0xFFB8C4D3.toInt()) })
        page.addView(Button(this).apply {
            text = "Recenter Quest tracking"
            setOnClickListener {
                val result = runCatching { runtimeSession?.recenterTracking()
                    ?: error("Runtime session service is not connected") }
                lastMessage = if (result.isSuccess) {
                    "Tracking origin recentered using the latest valid Quest head pose."
                } else {
                    "Unable to recenter: ${result.exceptionOrNull()?.message ?: "tracking unavailable"}"
                }
                refresh()
            }
        })
        page.addView(Button(this).apply {
            text = "Clear tracking recenter"
            setOnClickListener {
                val result = runCatching { runtimeSession?.clearTrackingRecenter()
                    ?: error("Runtime session service is not connected") }
                lastMessage = if (result.isSuccess) "Tracking origin reset to the Quest LOCAL space."
                    else "Unable to reset tracking origin: ${result.exceptionOrNull()?.message ?: "service unavailable"}"
                refresh()
            }
        })

        page.addView(text("Android app library", 20f, true).apply {
            setPadding(0, 24, 0, 8)
        })
        page.addView(text(
            "Browse and launch apps installed on the phone. Apps advertising the Khronos immersive-HMD category are marked; ordinary apps can be screen-mirrored in 2D, not converted into stereoscopic VR.",
            13f
        ).apply { setTextColor(0xFFB8C4D3.toInt()) })
        appSearch = EditText(this).apply {
            hint = "Search installed apps"
            setSingleLine(true)
            setTextColor(0xFFF2F5FA.toInt())
            setHintTextColor(0xFF8291A4.toInt())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    renderAppLibraryList(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        page.addView(appSearch)
        page.addView(Button(this).apply {
            text = "Refresh app library"
            setOnClickListener { refreshAppLibrary() }
        })
        appLibraryContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 8, 0, 8)
        }
        page.addView(appLibraryContainer)
        refreshAppLibrary()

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
                                    publishTrackingSample(sample)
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
                                    val control = runCatching { JSONObject(message) }.getOrNull()
                                    if (control?.optString("type") == "clock_pong") {
                                        recordClockSyncFromQuest(
                                            control.optLong("host_send_ns", -1L),
                                            control.optLong("quest_receive_ns", -1L),
                                            control.optLong("quest_send_ns", -1L)
                                        )
                                    } else {
                                        runOnUiThread {
                                            lastMessage = when (control?.optString("type")) {
                                                "hello_ack" -> "USB control channel ready; Quest capabilities received."
                                                "session_ready" -> "Quest OpenXR session is active over USB."
                                                "session_stopped" -> "Quest OpenXR session stopped."
                                                "pong" -> "USB control heartbeat received."
                                                else -> "USB control: " + (control?.optString("type") ?: "invalid message")
                                            }
                                            refresh()
                                        }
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
                                                mediaServer?.sendCodecConfig(config.bytes, cachedUsbWidth, cachedUsbHeight, cachedUsbPackedStereo)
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
                                        .put("hand_tracking")
                                        .put("haptics"))
                                    .toString()
                            )
                            cachedUsbCodecConfig?.let { config ->
                                tunnel.sendVideo(config, cachedUsbWidth, cachedUsbHeight, 0L, cachedUsbPackedStereo)
                            }
                            usbTunnelClient = tunnel
                            runOnUiThread {
                                session = session.copy(
                                    transport = TransportKind.USB,
                                    state = SessionState.State.CONNECTED
                                )
                                mediaPipeline?.requestKeyFrame()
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

    private fun startStereoTestStream() {
        if (mediaPipeline != null) {
            lastMessage = "Stereo test stream is already running."
            refresh()
            return
        }
        if (mediaServer == null) {
            mediaServer = MediaTcpServer { message ->
                runOnUiThread {
                    if (message.startsWith("Media receiver connected")) {
                        mediaPipeline?.requestKeyFrame()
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
                onEncodedAccessUnit = { unit, width, height, frameId, packedStereo ->
                    if ((unit.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        cachedUsbCodecConfig = unit
                        cachedUsbPackedStereo = packedStereo
                        cachedUsbWidth = width
                        cachedUsbHeight = height
                    }
                    forwardEncodedUnitToUsbOrWifi(unit, width, height, frameId, packedStereo)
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

    private fun startMonadoOutputStream() {
        if (mediaPipeline != null) {
            lastMessage = "Another video source is already running. Stop it before starting Monado output."
            refresh()
            return
        }
        val bridge = monadoQuestBridge
        if (bridge == null || !bridge.isConnected()) {
            bridge?.bind()
            lastMessage = "Connecting to the Monado runtime bridge. Wait for the connection message, then start OpenXR output again."
            refresh()
            return
        }
        if (!bridge.hasQuestViewConfiguration()) {
            lastMessage = "Quest eye configuration has not arrived yet. Connect AndroidVR Client over USB or Wi-Fi and wait for tracking before starting Monado output."
            refresh()
            return
        }
        if (mediaServer == null) {
            mediaServer = MediaTcpServer { message ->
                runOnUiThread {
                    if (message.startsWith("Media receiver connected")) mediaPipeline?.requestKeyFrame()
                    lastMessage = message
                    refresh()
                }
            }.also { it.start() }
        } else if (mediaServer?.isRunning == false) {
            mediaServer?.start()
        }

        val (recommendedWidth, recommendedHeight) = bridge.recommendedPackedOutputSize()
        var width = recommendedWidth
        var height = recommendedHeight
        var activePipeline: PhoneMediaPipeline? = null
        var outputSurface: Surface? = null
        var lastEncoderError: Exception? = null
        val candidates = listOf(
            recommendedWidth to recommendedHeight,
            2560 to 1440,
            1920 to 1080
        ).distinct()
        for ((candidateWidth, candidateHeight) in candidates) {
            val candidate = PhoneMediaPipeline(
                mediaServer = checkNotNull(mediaServer),
                width = candidateWidth,
                height = candidateHeight,
                bitRate = if (candidateWidth >= 3000) 24_000_000 else 14_000_000,
                frameRate = 60,
                onError = { message ->
                    runOnUiThread {
                        lastMessage = "Monado H.264 output error: $message"
                        refresh()
                    }
                },
                onEncodedAccessUnit = { unit, frameWidth, frameHeight, frameId, packedStereo ->
                    if ((unit.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        cachedUsbCodecConfig = unit
                        cachedUsbPackedStereo = packedStereo
                        cachedUsbWidth = frameWidth
                        cachedUsbHeight = frameHeight
                    }
                    forwardEncodedUnitToUsbOrWifi(unit, frameWidth, frameHeight, frameId, packedStereo)
                },
                sendToWifi = { usbTunnelClient == null }
            )
            try {
                outputSurface = candidate.start()
                activePipeline = candidate
                width = candidateWidth
                height = candidateHeight
                break
            } catch (error: Exception) {
                runCatching { candidate.stop() }
                lastEncoderError = error
            }
        }
        val pipeline = activePipeline
        val surface = outputSurface
        if (pipeline == null || surface == null) {
            lastMessage = "No supported H.264 encoder size was found for Monado output: ${lastEncoderError?.message ?: "unknown encoder error"}"
            refresh()
            return
        }
        if (!bridge.setOutputSurface(surface)) {
            runCatching { bridge.clearOutputSurface() }
            pipeline.stop()
            lastMessage = "Could not pass the encoder surface to Monado. Check that the runtime bridge is connected and both APKs use the same signing key."
            refresh()
            return
        }
        mediaPipeline = pipeline
        monadoOutputActive = true
        val route = if (usbTunnelClient != null) "USB with Wi-Fi fallback" else "Wi-Fi"
        val scaled = if (width != recommendedWidth || height != recommendedHeight) " (encoder fallback; compositor will scale to this surface)" else ""
        lastMessage = "Monado compositor output surface ready at ${width}x${height}$scaled. Launch a native OpenXR app from the phone library. Video route: $route. Close the XR app before stopping this source."
        refresh()
    }

    private fun recordClockSyncFromQuest(hostSendNs: Long, questReceiveNs: Long, questSendNs: Long) {
        val hostReceiveNs = SystemClock.elapsedRealtimeNanos()
        if (hostSendNs < 0L || questReceiveNs < 0L || questSendNs < questReceiveNs || hostReceiveNs < hostSendNs) return
        val roundTripNs = (hostReceiveNs - hostSendNs) - (questSendNs - questReceiveNs)
        if (roundTripNs !in 0L..500_000_000L) return
        val offsetNs = ((questReceiveNs - hostSendNs) + (questSendNs - hostReceiveNs)) / 2L
        publishClockSync(offsetNs, roundTripNs)
    }

    private fun publishClockSync(offsetNs: Long, roundTripNs: Long) {
        latestClockOffsetNs = offsetNs
        latestClockRoundTripNs = roundTripNs
        runCatching { runtimeSession?.updateClockSync(offsetNs, roundTripNs) }
    }

    private fun forwardEncodedUnitToUsbOrWifi(
        unit: EncodedAccessUnit,
        width: Int,
        height: Int,
        frameId: Long,
        packedStereo: Boolean
    ) {
        val tunnel = usbTunnelClient ?: return
        if (tunnel.sendVideo(unit, width, height, frameId, packedStereo)) return
        if ((unit.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
            mediaServer?.sendCodecConfig(unit.bytes, width, height, packedStereo)
        } else {
            mediaServer?.sendFrame(unit, width, height, frameId, packedStereo)
        }
    }

    private fun sendHapticToQuest(hand: String, amplitude: Float, durationNs: Long, frequencyHz: Float) {
        val command = JSONObject()
            .put("type", "haptic")
            .put("hand", hand)
            .put("amplitude", amplitude)
            .put("duration_ns", durationNs)
            .put("frequency_hz", frequencyHz)
            .toString()
        val usbSent = usbTunnelClient?.sendControl(command) == true
        val wifiSent = !usbSent && (wifiServer?.sendControlMessage(JSONObject(command)) == true)
        if (!usbSent && !wifiSent) {
            runOnUiThread {
                lastMessage = "Haptic request could not be delivered because no Quest control route is connected."
                refresh()
            }
        }
    }

    private fun bindRuntimeSessionService() {
        if (runtimeServiceBound) return
        val serviceIntent = Intent(this, RuntimeSessionService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
            else startService(serviceIntent)
        } catch (error: Exception) {
            lastMessage = "Unable to start the phone-side runtime service: ${error.message ?: "unknown error"}"
            return
        }
        runtimeServiceBound = bindService(
            serviceIntent,
            runtimeServiceConnection,
            Context.BIND_AUTO_CREATE
        )
        if (!runtimeServiceBound) lastMessage = "Unable to bind the Android runtime service."
    }

    private fun stopRuntimeSessionService() {
        runCatching { runtimeSession?.unregisterCallback(runtimeCallback) }
        if (runtimeServiceBound) {
            unbindService(runtimeServiceConnection)
            runtimeServiceBound = false
        }
        runtimeSession = null
        stopService(Intent(this, RuntimeSessionService::class.java))
    }

    private fun publishTrackingSample(sample: String) {
        runCatching {
            runtimeSession?.updateTrackingSample(sample)
            val recentered = runtimeSession?.getLatestTrackingJson().orEmpty()
            if (recentered.isNotBlank()) {
                monadoQuestBridge?.publishTrackingSample(recentered)
            } else {
                monadoQuestBridge?.publishTrackingSample(sample)
            }
        }
    }

    private fun refreshAppLibrary() {
        installedApps = runCatching { InstalledAppCatalog(this).listLaunchableApps() }
            .getOrElse {
                Toast.makeText(this, "Unable to read installed apps: ${it.message}", Toast.LENGTH_LONG).show()
                emptyList()
            }
        renderAppLibraryList(appSearch.text?.toString().orEmpty())
    }

    private fun renderAppLibraryList(filter: String) {
        if (!::appLibraryContainer.isInitialized) return
        appLibraryContainer.removeAllViews()
        val query = filter.trim().lowercase()
        val matches = installedApps.filter {
            query.isBlank() || it.label.lowercase().contains(query) ||
                it.packageName.lowercase().contains(query)
        }
        appLibraryContainer.addView(TextView(this).apply {
            text = "${matches.size} app(s) available"
            textSize = 12f
            setTextColor(0xFF9EADBF.toInt())
            setPadding(0, 4, 0, 8)
        })
        if (matches.isEmpty()) {
            appLibraryContainer.addView(TextView(this).apply {
                text = "No launchable apps match this search."
                textSize = 14f
                setTextColor(0xFFB8C4D3.toInt())
            })
            return
        }
        matches.forEach { app ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 3, 0, 3)
            }
            val iconSize = (48 * resources.displayMetrics.density).toInt()
            row.addView(ImageView(this).apply {
                setImageDrawable(app.icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
                setPadding(4, 4, 8, 4)
            })
            row.addView(TextView(this).apply {
                text = "${app.label}\n${app.packageName}\n" +
                    (if (app.advertisesOpenXr) "Advertises OpenXR immersive mode" else "Standard Android app · screen mirror mode")
                textSize = 13f
                setTextColor(0xFFF2F5FA.toInt())
                setPadding(4, 4, 8, 4)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(Button(this).apply {
                text = "Launch"
                setOnClickListener { launchInstalledApp(app) }
            })
            appLibraryContainer.addView(row)
        }
    }

    private fun launchInstalledApp(app: InstalledAndroidApp) {
        val launchIntent = packageManager.getLaunchIntentForPackage(app.packageName)
        if (launchIntent == null) {
            Toast.makeText(this, "No launcher activity for ${app.label}.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            runtimeSession?.setApplicationState("starting")
            startActivity(launchIntent)
            runtimeSession?.setApplicationState("running")
        }.onFailure {
            runCatching { runtimeSession?.setApplicationState("error") }
            Toast.makeText(this, "Unable to launch ${app.label}: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestScreenCapture() {
        if (mediaPipeline != null) {
            lastMessage = "Stop the current video source before starting phone screen mirroring."
            refresh()
            return
        }
        val manager = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_SCREEN_CAPTURE)
    }

    @Deprecated("Uses the platform MediaProjection consent result flow.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_SCREEN_CAPTURE) return
        if (resultCode != RESULT_OK || data == null) {
            lastMessage = "Phone screen capture was not authorized."
            refresh()
            return
        }
        startScreenCapture(resultCode, data)
    }

    private fun startScreenCapture(resultCode: Int, resultData: Intent) {
        if (mediaServer == null) {
            mediaServer = MediaTcpServer { message ->
                runOnUiThread {
                    if (message.startsWith("Media receiver connected")) mediaPipeline?.requestKeyFrame()
                    lastMessage = message
                    refresh()
                }
            }.also { it.start() }
        } else if (mediaServer?.isRunning == false) mediaServer?.start()

        try {
            val metrics = resources.displayMetrics
            val sourceWidth = metrics.widthPixels.coerceAtLeast(2)
            val sourceHeight = metrics.heightPixels.coerceAtLeast(2)
            val scale = minOf(TEST_WIDTH.toFloat() / sourceWidth, TEST_HEIGHT.toFloat() / sourceHeight)
            captureWidth = ((sourceWidth * scale).toInt().coerceAtLeast(64) / 16) * 16
            captureHeight = ((sourceHeight * scale).toInt().coerceAtLeast(64) / 16) * 16
            val pipeline = PhoneMediaPipeline(
                mediaServer = checkNotNull(mediaServer),
                width = captureWidth,
                height = captureHeight,
                bitRate = 4_000_000,
                frameRate = 60,
                packedStereo = false,
                onError = { message ->
                    runOnUiThread { lastMessage = "Screen mirror encoder error: $message"; refresh() }
                },
                onEncodedAccessUnit = { unit, width, height, frameId, packedStereo ->
                    if ((unit.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        cachedUsbCodecConfig = unit
                        cachedUsbPackedStereo = packedStereo
                        cachedUsbWidth = width
                        cachedUsbHeight = height
                    }
                    forwardEncodedUnitToUsbOrWifi(unit, width, height, frameId, packedStereo)
                },
                sendToWifi = { usbTunnelClient == null }
            )
            val surface = pipeline.start()
            mediaPipeline = pipeline
            pendingCaptureSurface = surface

            val serviceIntent = Intent(this, ScreenCaptureService::class.java)
                .putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                .putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, resultData)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent)
            else startService(serviceIntent)
            screenCaptureBound = bindService(
                Intent(this, ScreenCaptureService::class.java),
                screenCaptureConnection,
                Context.BIND_AUTO_CREATE
            )
            check(screenCaptureBound) { "Unable to bind screen capture service" }
            lastMessage = "Starting Android screen mirror. Confirm the system screen-sharing prompt."
        } catch (error: Exception) {
            stopScreenCapture()
            lastMessage = "Unable to start phone screen mirroring: ${error.message ?: error.javaClass.simpleName}"
        }
        refresh()
    }

    private fun stopScreenCapture() {
        runCatching { screenCaptureControl?.stopCapture() }
        screenCaptureControl = null
        if (screenCaptureBound) {
            runCatching { unbindService(screenCaptureConnection) }
            screenCaptureBound = false
        }
        runCatching { stopService(Intent(this, ScreenCaptureService::class.java)) }
        pendingCaptureSurface = null
        if (testPatternRenderer == null) {
            mediaPipeline?.stop()
            mediaPipeline = null
        }
    }

    private fun stopStereoTestStream() {
        if (monadoOutputActive) {
            runCatching { monadoQuestBridge?.clearOutputSurface() }
            monadoOutputActive = false
        }
        stopScreenCapture()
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
            mediaServer?.sendCodecConfig(config.bytes, cachedUsbWidth, cachedUsbHeight, cachedUsbPackedStereo)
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
                        }
                        lastMessage = message
                        refresh()
                    }
                }.also { it.start() }
            } else if (mediaServer?.isRunning == false) mediaServer?.start()
            trackingServer?.stop()
            trackingServer = TrackingTcpServer(
                onSample = { sample -> publishTrackingSample(sample) }
            ) { message ->
                runOnUiThread { lastMessage = message; refresh() }
            }.also { it.start() }
            wifiServer = WifiHostServer(onStatus = { message ->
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
            }, onClockSync = { offsetNs, roundTripNs -> publishClockSync(offsetNs, roundTripNs) }).also { it.start() }
            lastMessage = "Starting Wi-Fi listeners on TCP ports 47777 (control), 47778 (video), and 47779 (tracking)…"
            refresh()
        } else {
            lastMessage = "USB descriptor diagnostics (Wi-Fi listeners are left running):\n" +
                UsbDiagnostics.describeAttachedDevices(this)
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
        "Phone IP: ${phoneIpv4Addresses()}\nControl port: 47777\nMedia port: 47778\nTracking port: 47779\nUSB tunnel port: 47877\n" +
            "Transport: Not selected\nSession: IDLE"

    private fun refresh() {
        if (!::status.isInitialized || !::details.isInitialized) return
        val connected = wifiControlConnected || usbTunnelClient != null
        status.text = if (connected) "HEADSET: CONNECTED" else "HEADSET: NOT CONNECTED"
        val activeTransports = buildList {
            if (wifiServer?.isRunning == true) add("Wi-Fi")
            if (usbTunnelClient != null) add("USB")
        }.joinToString(" + ").ifBlank { session.transport?.toString() ?: "Not selected" }
        details.text = "Phone IP: ${phoneIpv4Addresses()}\nControl port: 47777\nMedia port: 47778\nTracking port: 47779\nUSB tunnel port: 47877\n" +
            "Transport: $activeTransports\nSession: ${session.state}\n\n$lastMessage"
    }

    override fun onDestroy() {
        stopStereoTestStream()
        monadoQuestBridge?.close()
        monadoQuestBridge = null
        stopUsbTunnel()
        wifiServer?.stop()
        wifiServer = null
        trackingServer?.stop()
        trackingServer = null
        mediaServer?.stop()
        mediaServer = null
        runCatching { runtimeSession?.unregisterCallback(runtimeCallback) }
        if (runtimeServiceBound) {
            unbindService(runtimeServiceConnection)
            runtimeServiceBound = false
        }
        runtimeSession = null
        if (usbReceiverRegistered) {
            try { unregisterReceiver(usbPermissionReceiver) } catch (_: Exception) {}
            usbReceiverRegistered = false
        }
        super.onDestroy()
    }

    companion object {
        private const val TEST_WIDTH = 1280
        private const val TEST_HEIGHT = 720
        private const val REQUEST_SCREEN_CAPTURE = 5101
    }
}

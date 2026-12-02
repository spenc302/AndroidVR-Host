package com.androidvrhost

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.view.ViewGroup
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
import com.androidvrhost.media.MediaTcpServer
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var transportSpinner: Spinner
    private var session = SessionState()
    private var wifiServer: WifiHostServer? = null
    private var mediaServer: MediaTcpServer? = null
    private var lastMessage = "Start the Wi-Fi listener, then connect from AndroidVR Client on Quest."

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        page.addView(text("Phone-powered VR host · v0.3.0", 14f).apply {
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
                android.R.layout.simple_spinner_dropdown_item, listOf("Wi-Fi", "USB diagnostics"))
        }
        page.addView(transportSpinner)

        page.addView(Button(this).apply {
            text = "Start selected transport"
            setOnClickListener { startSelectedTransport() }
        })
        page.addView(Button(this).apply {
            text = "Stop host"
            setOnClickListener {
                wifiServer?.stop()
                wifiServer = null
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
            "1. Put the phone and Quest on the same Wi-Fi network.\n" +
            "2. Start the Wi-Fi listener.\n" +
            "3. Enter the phone IP and port 47777 in AndroidVR Client.\n" +
            "4. Keep this app open while testing.",
            14f
        ).apply { setTextColor(0xFFB8C4D3.toInt()) })

        page.addView(text("Compatibility modules", 20f, true).apply {
            setPadding(0, 24, 0, 8)
        })
        page.addView(text(
            "OpenXR: remote bridge planned\nOpenVR: adapter planned\nOculus: adapter planned\n" +
            "Wine / Box64: not integrated\nH.264 codec + media transport: source added; renderer/tracking pending",
            14f
        ).apply { setTextColor(0xFFB8C4D3.toInt()) })

        page.addView(text("Diagnostics", 20f, true).apply {
            setPadding(0, 24, 0, 8)
        })
        setContentView(ScrollView(this).apply { addView(page) })
        refresh()
    }

    private fun startSelectedTransport() {
        if (transportSpinner.selectedItemPosition == 0) {
            if (wifiServer != null && session.state != SessionState.State.ERROR) {
                lastMessage = "Wi-Fi listener is already running."
                refresh()
                return
            }
            wifiServer?.stop()
            wifiServer = null
            session = session.copy(transport = TransportKind.WIFI, state = SessionState.State.DISCOVERING)
            mediaServer?.stop()
            mediaServer = MediaTcpServer { message ->
                runOnUiThread { lastMessage = message; refresh() }
            }.also { it.start() }
            wifiServer = WifiHostServer { message ->
                runOnUiThread {
                    lastMessage = message
                    session = session.copy(
                        state = if (message.startsWith("Connected to")) SessionState.State.CONNECTED
                        else if (message.contains("listening")) SessionState.State.DISCOVERING
                        else if (message.contains("stopped")) SessionState.State.IDLE
                        else if (message.startsWith("Client disconnected")) SessionState.State.DISCOVERING
                        else if (message.startsWith("Wi-Fi host error")) SessionState.State.ERROR
                        else session.state
                    )
                    refresh()
                }
            }.also { it.start() }
            lastMessage = "Starting Wi-Fi listener on TCP port 47777…"
            refresh()
        } else {
            wifiServer?.stop()
            wifiServer = null
            mediaServer?.stop()
            mediaServer = null
            session = session.copy(transport = TransportKind.USB, state = SessionState.State.DISCONNECTED)
            lastMessage = "USB discovery only (not a data connection):\n" +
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
        "Phone IP: ${phoneIpv4Addresses()}\nControl port: 47777\nMedia port: 47778\n" +
        "Transport: Not selected\nSession: IDLE"

    private fun refresh() {
        if (!::status.isInitialized || !::details.isInitialized) return
        val connected = session.state == SessionState.State.CONNECTED
        status.text = if (connected) "HEADSET: CONNECTED" else "HEADSET: NOT CONNECTED"
        details.text = "Phone IP: ${phoneIpv4Addresses()}\nControl port: 47777\nMedia port: 47778\n" +
            "Transport: ${session.transport ?: "Not selected"}\nSession: ${session.state}\n\n$lastMessage"
    }

    override fun onDestroy() {
        wifiServer?.stop()
        wifiServer = null
        mediaServer?.stop()
        mediaServer = null
        super.onDestroy()
    }
}

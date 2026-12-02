package com.androidvrhost

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.androidvrhost.core.SessionState
import com.androidvrhost.transport.TransportKind

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var transportSpinner: Spinner
    private var session = SessionState()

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
        page.addView(text("Phone-powered VR host · v0.1.0", 14f).apply {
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
                android.R.layout.simple_spinner_dropdown_item, listOf("Wi-Fi", "USB"))
        }
        page.addView(transportSpinner)
        page.addView(Button(this).apply {
            text = "Check connection"
            setOnClickListener { checkSelectedTransport() }
        })
        page.addView(Button(this).apply {
            text = "End session"
            setOnClickListener {
                session = session.copy(state = SessionState.State.IDLE)
                update("Session ended. No transport is active.")
            }
        })
        page.addView(text("Compatibility modules", 20f, true).apply {
            setPadding(0, 24, 0, 8)
        })
        page.addView(text(
            "OpenXR: interface planned\nOpenVR: adapter planned\nOculus: adapter planned\nWine / Box64: not integrated\nVideo / tracking: not implemented",
            14f).apply { setTextColor(0xFFB8C4D3.toInt()) })
        page.addView(text("Diagnostics", 20f, true).apply { setPadding(0, 24, 0, 8) })
        page.addView(text(
            "This prototype does not claim a live Quest connection. The next milestone is a verified phone-to-Quest control channel and a stereo test scene.",
            14f).apply { setTextColor(0xFFB8C4D3.toInt()) })
        setContentView(ScrollView(this).apply { addView(page) })
    }

    private fun checkSelectedTransport() {
        val kind = if (transportSpinner.selectedItemPosition == 0) TransportKind.WIFI else TransportKind.USB
        session = session.copy(transport = kind, state = SessionState.State.DISCONNECTED)
        update(when (kind) {
            TransportKind.WIFI -> "Wi-Fi selected. Discovery and handshake are not implemented yet."
            TransportKind.USB -> "USB selected. USB topology detection and transport are not implemented yet."
        })
    }

    private fun statusText() =
        "Host: Android device\nTransport: Not selected\nSession: IDLE\nStreaming: Not implemented in v0.1"

    private fun update(message: String) {
        status.text = "HEADSET: NOT CONNECTED"
        details.text = "Host: Android device\nTransport: ${session.transport ?: "Not selected"}\nSession: ${session.state}\n\n$message"
    }
}

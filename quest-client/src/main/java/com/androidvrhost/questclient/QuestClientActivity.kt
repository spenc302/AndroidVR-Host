package com.androidvrhost.questclient

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

class QuestClientActivity : Activity() {
    private lateinit var addressInput: EditText
    private lateinit var statusView: TextView
    @Volatile private var socket: Socket? = null
    @Volatile private var connected = false
    private val executor = Executors.newSingleThreadExecutor()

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
        fun label(value: String, size: Float, bold: Boolean = false) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(0xFFF2F5FA.toInt())
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

        page.addView(label("AndroidVR Client", 26f, true))
        page.addView(label("Quest companion · control-channel prototype", 14f).apply {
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
            "Protocol: TCP · Port: 47777\nHandshake: protocol v1.0\nOpenXR loader probe: v0.3 · Stereo rendering/tracking: pending",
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
        setStatus("Connecting to $host:47777…")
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
                        .put("pose_6dof").put("touch_input").put("haptics")))

                val readyLine = input.readLine() ?: error("Host did not confirm session")
                val ready = JSONObject(readyLine)
                require(ready.optString("type") == "session_ready") { "Session was not accepted" }
                connected = true
                runOnUiThread { setStatus("CONNECTED · control channel active") }

                while (connected && !connection.isClosed) {
                    val line = input.readLine() ?: break
                    val message = JSONObject(line)
                    when (message.optString("type")) {
                        "ping" -> send(output, JSONObject()
                            .put("type", "pong")
                            .put("timestamp_ms", message.optLong("timestamp_ms")))
                        "stop_stream" -> setStatus("Host stopped the stream.")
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

    private fun send(output: BufferedWriter, message: JSONObject) {
        output.write(message.toString())
        output.newLine()
        output.flush()
    }

    private fun disconnect() {
        connected = false
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        setStatus("Disconnected.")
    }

    private fun setStatus(message: String) {
        runOnUiThread { statusView.text = "STATUS: $message" }
    }

    override fun onDestroy() {
        disconnect()
        executor.shutdownNow()
        super.onDestroy()
    }

    companion object { private const val PORT = 47777 }
}

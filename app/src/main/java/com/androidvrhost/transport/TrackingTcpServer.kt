package com.androidvrhost.transport

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException

/** Receives Quest OpenXR tracking samples on a dedicated Wi-Fi socket. */
class TrackingTcpServer(
    private val port: Int = DEFAULT_PORT,
    private val onSample: (String) -> Unit = {},
    private val onStatus: (String) -> Unit
) {
    @Volatile private var running = false
    @Volatile private var server: ServerSocket? = null
    @Volatile private var client: Socket? = null
    private var worker: Thread? = null

    val isRunning: Boolean get() = running

    fun start() {
        if (running) return
        running = true
        worker = Thread({
            try {
                ServerSocket(port).use { listener ->
                    server = listener
                    onStatus("Tracking listener on TCP $port")
                    var lastSampleStatusNs = 0L
                    while (running) {
                        val accepted = listener.accept()
                        client = accepted
                        accepted.tcpNoDelay = true
                        accepted.keepAlive = true
                        try {
                            val reader = BufferedReader(
                                InputStreamReader(accepted.getInputStream(), Charsets.UTF_8)
                            )
                            while (running && !accepted.isClosed) {
                                val line = reader.readLine() ?: break
                                if (line.length > MAX_LINE_CHARS) {
                                    onStatus("Rejected oversized tracking sample.")
                                    break
                                }
                                val sample = JSONObject(line)
                                onSample(line)
                                require(sample.optString("type") == "tracking_sample") {
                                    "Unexpected tracking message"
                                }
                                val head = sample.optJSONObject("head")
                                val hands = sample.optJSONObject("hands")
                                val headValid = head?.optBoolean("valid", false) == true
                                val left = hands?.optJSONObject("left")?.optBoolean("active", false) == true
                                val right = hands?.optJSONObject("right")?.optBoolean("active", false) == true
                                val nowNs = System.nanoTime()
                                if (nowNs - lastSampleStatusNs >= 1_000_000_000L) {
                                    lastSampleStatusNs = nowNs
                                    onStatus("Tracking received · head=" + (if (headValid) "valid" else "invalid") +
                                        " · hands L=" + (if (left) "active" else "off") +
                                        " R=" + (if (right) "active" else "off"))
                                }
                            }
                        } catch (error: Exception) {
                            if (running && error !is SocketException) {
                                onStatus("Tracking receiver error: " + (error.message ?: "invalid sample"))
                            }
                        } finally {
                            try { accepted.close() } catch (_: Exception) {}
                            if (client === accepted) client = null
                            if (running) onStatus("Tracking sender disconnected")
                        }
                    }
                }
            } catch (error: Exception) {
                if (running) onStatus("Tracking server error: " + (error.message ?: "unknown"))
            } finally {
                running = false
                server = null
            }
        }, "AndroidVR-TrackingServer").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        try { client?.close() } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        worker?.interrupt()
        worker = null
    }

    companion object {
        const val DEFAULT_PORT = 47779
        private const val MAX_LINE_CHARS = 32 * 1024
    }
}

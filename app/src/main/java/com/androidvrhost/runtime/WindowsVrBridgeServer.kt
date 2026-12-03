package com.androidvrhost.runtime

import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Loopback-only IPC endpoint for the Windows-ABI guest runtime.
 *
 * This is the Android host half of the bridge. The Windows OpenXR/OpenVR
 * guest-side loader still has to be implemented inside the Wine/Winlator
 * environment. Never bind this endpoint to a LAN interface.
 */
class WindowsVrBridgeServer(
    private val trackingJson: () -> String?,
    private val actionStateJson: () -> String?,
    private val requestHaptic: (String, Float, Long, Float) -> Unit,
    private val onStatus: (String) -> Unit = {}
) : AutoCloseable {
    companion object {
        const val DEFAULT_PORT = 47900
        private const val MAX_LINE_CHARS = 64 * 1024
    }

    private val running = AtomicBoolean(false)
    private val random = SecureRandom()
    private val token = ByteArray(32).also(random::nextBytes).joinToString("") { "%02x".format(it) }
    @Volatile private var server: ServerSocket? = null
    @Volatile private var worker: Thread? = null

    val authToken: String get() = token
    val isRunning: Boolean get() = running.get()

    @Synchronized
    fun start(port: Int = DEFAULT_PORT) {
        require(port in 1024..65535)
        if (running.get()) return
        val listener = ServerSocket(port, 4, InetAddress.getByName("127.0.0.1"))
        listener.soTimeout = 1_000
        server = listener
        running.set(true)
        worker = Thread({ acceptLoop(listener) }, "androidvr-windows-vr-bridge").apply {
            isDaemon = true
            start()
        }
        onStatus("Windows VR bridge listening on loopback:$port.")
    }

    private fun acceptLoop(listener: ServerSocket) {
        while (running.get()) {
            try {
                val client = listener.accept()
                client.tcpNoDelay = true
                Thread({ handleClient(client) }, "androidvr-windows-vr-client").apply {
                    isDaemon = true
                    start()
                }
            } catch (_: java.net.SocketTimeoutException) {
                // Periodically re-check the running flag.
            } catch (error: Exception) {
                if (running.get()) onStatus("Windows VR bridge listener error: ${error.message}")
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 5_000
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(client.getOutputStream(), Charsets.UTF_8))
            fun send(value: JSONObject) {
                writer.write(value.toString())
                writer.newLine()
                writer.flush()
            }

            val helloLine = readBoundedLine(reader) ?: return
            val hello = runCatching { JSONObject(helloLine) }.getOrNull() ?: return
            if (hello.optString("type") != "hello" ||
                hello.optInt("protocol_major", -1) != 1 ||
                !constantTimeEquals(hello.optString("token"), token)) {
                send(JSONObject().put("type", "error").put("code", "unauthorized"))
                return
            }
            send(JSONObject()
                .put("type", "hello_ack")
                .put("protocol_major", 1)
                .put("protocol_minor", 0)
                .put("capabilities", org.json.JSONArray()
                    .put("tracking")
                    .put("actions")
                    .put("haptics")))

            onStatus("Windows VR guest connected over loopback.")
            try {
                while (running.get() && !client.isClosed) {
                    val line = readBoundedLine(reader) ?: break
                    val request = runCatching { JSONObject(line) }.getOrNull()
                    if (request == null) {
                        send(error("invalid_json"))
                        continue
                    }
                    val id = request.optLong("id", -1L)
                    val response = when (request.optString("type")) {
                        "get_tracking" -> {
                            val sample = trackingJson()
                            if (sample.isNullOrBlank()) error("tracking_unavailable", id)
                            else JSONObject(sample).put("type", "tracking").put("id", id)
                        }
                        "get_actions" -> {
                            val sample = actionStateJson()
                            if (sample.isNullOrBlank()) error("actions_unavailable", id)
                            else JSONObject(sample).put("id", id)
                        }
                        "haptic" -> {
                            val hand = request.optString("hand")
                            val amplitude = request.optDouble("amplitude", Double.NaN).toFloat()
                            val duration = request.optLong("duration_ns", -1L)
                            val frequency = request.optDouble("frequency_hz", 0.0).toFloat()
                            if (hand !in setOf("left", "right") ||
                                !amplitude.isFinite() || amplitude !in 0f..1f ||
                                duration !in 1L..2_000_000_000L ||
                                !frequency.isFinite() ||
                                !(frequency == 0f || frequency in 1f..320f)) {
                                error("invalid_haptic", id)
                            } else {
                                requestHaptic(hand, amplitude, duration, frequency)
                                JSONObject().put("type", "haptic_ack").put("id", id)
                            }
                        }
                        "ping" -> JSONObject().put("type", "pong").put("id", id)
                        else -> error("unknown_request", id)
                    }
                    send(response)
                }
            } catch (error: Exception) {
                if (running.get()) onStatus("Windows VR guest disconnected: ${error.message}")
            }
        }
    }

    private fun readBoundedLine(reader: BufferedReader): String? {
        val result = StringBuilder()
        while (result.length <= MAX_LINE_CHARS) {
            val value = reader.read()
            if (value < 0) return if (result.isEmpty()) null else result.toString()
            if (value == '\n'.code) return result.toString().trimEnd('\r')
            result.append(value.toChar())
        }
        throw IllegalArgumentException("Windows VR bridge message exceeds $MAX_LINE_CHARS characters")
    }

    private fun error(code: String, id: Long = -1L) =
        JSONObject().put("type", "error").put("code", code).put("id", id)

    private fun constantTimeEquals(left: String, right: String): Boolean {
        if (left.length != right.length) return false
        var difference = 0
        for (index in left.indices) difference = difference or (left[index].code xor right[index].code)
        return difference == 0
    }

    @Synchronized
    override fun close() {
        if (!running.getAndSet(false)) return
        runCatching { server?.close() }
        server = null
        worker?.interrupt()
        worker = null
        onStatus("Windows VR bridge stopped.")
    }
}

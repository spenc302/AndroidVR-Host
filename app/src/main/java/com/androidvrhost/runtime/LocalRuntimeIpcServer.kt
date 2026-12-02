package com.androidvrhost.runtime

import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.MessageDigest
import java.util.UUID

/**
 * Phone-local control endpoint for compatibility adapters running alongside Wine/Winlator.
 *
 * It deliberately binds to 127.0.0.1 only. It is not a Quest transport and must never be
 * exposed on the Wi-Fi/LAN interfaces. Image-resource sharing and haptics are not implemented
 * by this first IPC slice; unsupported requests receive explicit errors.
 */
class LocalRuntimeIpcServer(
    private val pairingToken: String,
    private val onStatus: (String) -> Unit = {}
) {
    @Volatile private var running = false
    @Volatile private var listener: ServerSocket? = null
    @Volatile private var client: Socket? = null
    @Volatile private var latestTrackingJson: String? = null
    @Volatile private var latestTrackingAtNs: Long = 0L
    @Volatile private var activeClientApi: String? = null
    @Volatile private var applicationState: String = "idle"
    private val sessionId = UUID.randomUUID().toString()
    private var worker: Thread? = null

    val isRunning: Boolean get() = running

    fun start() {
        if (running) return
        running = true
        worker = Thread({
            try {
                val socketServer = ServerSocket()
                socketServer.reuseAddress = true
                socketServer.bind(
                    InetSocketAddress(InetAddress.getByName("127.0.0.1"), DEFAULT_PORT),
                    2
                )
                listener = socketServer
                onStatus("Phone-local runtime IPC listening on 127.0.0.1:$DEFAULT_PORT")
                while (running) {
                    val accepted = socketServer.accept()
                    client = accepted
                    try {
                        accepted.tcpNoDelay = true
                        accepted.keepAlive = true
                        handleClient(accepted)
                    } catch (error: Exception) {
                        if (running && error !is SocketException) {
                            onStatus("Runtime IPC client disconnected: " +
                                (error.message ?: "protocol error"))
                        }
                    } finally {
                        try { accepted.close() } catch (_: Exception) {}
                        if (client === accepted) client = null
                        activeClientApi = null
                    }
                }
            } catch (error: Exception) {
                if (running) onStatus("Runtime IPC server error: " +
                    (error.message ?: error.javaClass.simpleName))
            } finally {
                running = false
                try { listener?.close() } catch (_: Exception) {}
                listener = null
                client = null
                onStatus("Phone-local runtime IPC stopped")
            }
        }, "AndroidVR-Local-Runtime-IPC").apply {
            isDaemon = true
            start()
        }
    }

    /** Called by either Quest tracking transport; the latest valid sample is served to adapters. */
    fun updateTrackingSample(json: String) {
        val sample = runCatching { JSONObject(json) }.getOrNull() ?: return
        if (sample.optString("type") != "tracking_sample") return
        latestTrackingJson = sample.toString()
        latestTrackingAtNs = System.nanoTime()
    }

    private fun handleClient(socket: Socket) {
        socket.soTimeout = HANDSHAKE_TIMEOUT_MS
        val input = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        val output = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
        val helloLine = readLimitedLine(input) ?: throw IOException("Client closed before hello")
        val hello = JSONObject(helloLine)
        require(hello.optString("type") == "hello") { "First IPC message must be hello" }
        require(hello.optInt("protocol_major", -1) == PROTOCOL_MAJOR) {
            "Runtime IPC protocol major version mismatch"
        }
        val suppliedToken = hello.optString("token")
        require(constantTimeEquals(pairingToken, suppliedToken)) { "Runtime IPC authentication failed" }

        val api = hello.optString("api", "unknown").lowercase()
        require(api in SUPPORTED_API_NAMES) { "Unsupported API adapter name" }
        activeClientApi = api
        socket.soTimeout = 0

        send(output, JSONObject()
            .put("type", "hello_ack")
            .put("protocol_major", PROTOCOL_MAJOR)
            .put("protocol_minor", PROTOCOL_MINOR)
            .put("session_id", sessionId)
            .put("client_api", api)
            .put("host", "AndroidVR Host")
            .put("endpoint_scope", "loopback")
            .put("capabilities", JSONObject()
                .put("tracking_query", true)
                .put("session_status", true)
                .put("frame_submission", false)
                .put("haptics", false)
                .put("view_configuration", false)))

        onStatus("Runtime adapter connected: $api")
        while (running && !socket.isClosed) {
            val line = readLimitedLine(input) ?: break
            val request = JSONObject(line)
            val response = dispatch(request)
            send(output, response)
            if (request.optString("type") == "close") break
        }
    }

    private fun dispatch(request: JSONObject): JSONObject {
        val requestId = request.opt("request_id") ?: JSONObject.NULL
        return when (request.optString("type")) {
            "ping" -> JSONObject()
                .put("type", "pong")
                .put("request_id", requestId)
                .put("host_time_ns", System.nanoTime())

            "get_status" -> JSONObject()
                .put("type", "status")
                .put("request_id", requestId)
                .put("session_id", sessionId)
                .put("application_state", applicationState)
                .put("active_api", activeClientApi ?: JSONObject.NULL)
                .put("tracking_available", latestTrackingJson != null)
                .put("tracking_age_ms", trackingAgeMs())

            "get_tracking" -> {
                val sample = latestTrackingJson
                JSONObject()
                    .put("type", "tracking_result")
                    .put("request_id", requestId)
                    .put("sample", sample?.let { JSONObject(it) } ?: JSONObject.NULL)
                    .put("age_ms", trackingAgeMs())
            }

            "set_application_state" -> {
                val next = request.optString("state")
                if (next !in APPLICATION_STATES) {
                    errorResponse(requestId, "invalid_state", "Unsupported application state")
                } else {
                    applicationState = next
                    JSONObject().put("type", "ack").put("request_id", requestId)
                }
            }

            "submit_frame" -> errorResponse(
                requestId,
                "frame_transport_not_ready",
                "Eye-image resource sharing is not implemented in this IPC version"
            )

            "get_views" -> errorResponse(
                requestId,
                "view_configuration_not_ready",
                "Quest view configuration has not yet been connected to the phone session service"
            )

            "haptic", "recenter" -> errorResponse(
                requestId,
                "feature_not_ready",
                "This command is not implemented in the current IPC version"
            )

            "close" -> JSONObject().put("type", "ack").put("request_id", requestId)

            else -> errorResponse(requestId, "unknown_request", "Unknown runtime IPC request")
        }
    }

    private fun trackingAgeMs(): Long {
        val timestamp = latestTrackingAtNs
        return if (timestamp == 0L) -1L else ((System.nanoTime() - timestamp) / 1_000_000L)
    }

    private fun errorResponse(id: Any?, code: String, message: String) = JSONObject()
        .put("type", "error")
        .put("request_id", id ?: JSONObject.NULL)
        .put("code", code)
        .put("message", message)

    private fun send(output: BufferedWriter, message: JSONObject) {
        output.write(message.toString())
        output.newLine()
        output.flush()
    }

    private fun readLimitedLine(input: BufferedReader): String? {
        val line = StringBuilder()
        while (true) {
            val value = input.read()
            if (value < 0) return if (line.isEmpty()) null else line.toString()
            if (value == '\n'.code) return line.toString().removeSuffix("\r")
            if (line.length >= MAX_LINE_CHARS) throw IOException("Runtime IPC message too large")
            line.append(value.toChar())
        }
    }

    private fun constantTimeEquals(expected: String, actual: String): Boolean {
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            actual.toByteArray(Charsets.UTF_8)
        )
    }

    fun stop() {
        running = false
        try { client?.close() } catch (_: Exception) {}
        try { listener?.close() } catch (_: Exception) {}
        worker?.interrupt()
        worker = null
    }

    companion object {
        const val DEFAULT_PORT = 47780
        private const val PROTOCOL_MAJOR = 1
        private const val PROTOCOL_MINOR = 0
        private const val HANDSHAKE_TIMEOUT_MS = 10_000
        private const val MAX_LINE_CHARS = 64 * 1024
        private val SUPPORTED_API_NAMES = setOf("openxr", "openvr", "oculus")
        private val APPLICATION_STATES = setOf("idle", "starting", "running", "stopping", "error")
    }
}

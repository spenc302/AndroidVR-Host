package com.androidvrhost.transport

import org.json.JSONObject
import android.os.SystemClock
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException

/**
 * Development control-channel server. This is intentionally a foreground-session
 * prototype: keep the host activity open while connected. Pairing/authentication
 * and media transport are not part of this milestone yet.
 */
class WifiHostServer(
    private val onStatus: (String) -> Unit,
    private val onClockSync: (questMinusHostOffsetNs: Long, roundTripNs: Long) -> Unit = { _, _ -> }
) {
    @Volatile private var running = false
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var clientSocket: Socket? = null
    @Volatile private var activeOutput: BufferedWriter? = null
    private val outputLock = Any()
    private var worker: Thread? = null

    fun start(port: Int = DEFAULT_PORT) {
        if (running) return
        running = true
        worker = Thread({
            try {
                val listener = ServerSocket(port)
                serverSocket = listener
                onStatus("Wi-Fi host listening on TCP port $port")
                while (running) {
                    val socket = listener.accept()
                    clientSocket = socket
                    try {
                        handleClient(socket)
                    } catch (e: Exception) {
                        if (running) onStatus("Client disconnected: ${e.message ?: "connection error"}")
                    } finally {
                        try { socket.close() } catch (_: Exception) {}
                        clientSocket = null
                    }
                }
            } catch (e: Exception) {
                if (running) onStatus("Wi-Fi host error: ${e.message ?: "unknown error"}")
            } finally {
                running = false
                try { serverSocket?.close() } catch (_: Exception) {}
                serverSocket = null
                onStatus("Wi-Fi host stopped")
            }
        }, "AndroidVR-WiFiHost").apply { isDaemon = true; start() }
    }

    private fun handleClient(socket: Socket) {
        socket.soTimeout = 8_000
        socket.tcpNoDelay = true
        socket.keepAlive = true
        val input = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        val output = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))

        send(output, JSONObject()
            .put("type", "hello")
            .put("protocol_major", 1)
            .put("protocol_minor", 0)
            .put("host_name", "AndroidVR Host"))

        val ackLine = input.readLine() ?: throw SocketException("Quest closed before handshake")
        val ack = JSONObject(ackLine)
        require(ack.optString("type") == "hello_ack") { "Unexpected handshake message" }
        require(ack.optInt("protocol_major", -1) == 1) { "Protocol major version mismatch" }

        val clientName = ack.optString("client_name", "Quest Client")
        activeOutput = output
        try {
            send(output, JSONObject()
                .put("type", "session_ready")
                .put("protocol_major", 1)
                .put("protocol_minor", 0))
            onStatus("Connected to $clientName · control channel active")

            while (running && !socket.isClosed) {
                val hostSendNs = SystemClock.elapsedRealtimeNanos()
                send(output, JSONObject()
                    .put("type", "ping")
                    .put("timestamp_ms", System.currentTimeMillis())
                    .put("host_send_ns", hostSendNs))
                val line = input.readLine() ?: throw SocketException("Quest connection closed")
                val message = JSONObject(line)
                when (message.optString("type")) {
                    "pong" -> {
                        val echoedHostSendNs = message.optLong("host_send_ns", -1L)
                        val questReceiveNs = message.optLong("quest_receive_ns", -1L)
                        val questSendNs = message.optLong("quest_send_ns", -1L)
                        val hostReceiveNs = SystemClock.elapsedRealtimeNanos()
                        if (echoedHostSendNs == hostSendNs && questReceiveNs >= 0L &&
                            questSendNs >= questReceiveNs && hostReceiveNs >= hostSendNs) {
                            val roundTripNs = (hostReceiveNs - hostSendNs) - (questSendNs - questReceiveNs)
                            if (roundTripNs in 0L..500_000_000L) {
                                val offsetNs = ((questReceiveNs - hostSendNs) +
                                    (questSendNs - hostReceiveNs)) / 2L
                                onClockSync(offsetNs, roundTripNs)
                            }
                        }
                        onStatus("Connected to " + clientName + " · heartbeat and clock sync OK")
                    }
                    "goodbye" -> return
                    else -> onStatus("Connected to " + clientName + " · received " + message.optString("type", "unknown"))
                }
                Thread.sleep(1_000L)
            }
        } finally {
            if (activeOutput === output) activeOutput = null
        }
    }

    fun sendControlMessage(message: JSONObject): Boolean {
        val output = activeOutput ?: return false
        return runCatching { send(output, message) }.isSuccess
    }

    private fun send(output: BufferedWriter, message: JSONObject) {
        synchronized(outputLock) {
            output.write(message.toString())
            output.newLine()
            output.flush()
        }
    }

    fun stop() {
        running = false
        activeOutput = null
        try { clientSocket?.close() } catch (_: Exception) {}
        try { serverSocket?.close() } catch (_: Exception) {}
        worker?.interrupt()
        worker = null
    }

    companion object { const val DEFAULT_PORT = 47777 }
}

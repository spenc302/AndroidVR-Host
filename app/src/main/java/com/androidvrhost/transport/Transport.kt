package com.androidvrhost.transport

enum class TransportKind { WIFI, USB }

data class PeerInfo(val id: String, val displayName: String, val address: String? = null)

interface HostTransport {
    val kind: TransportKind
    suspend fun discover(): List<PeerInfo>
    suspend fun connect(peer: PeerInfo): TransportConnection
}

interface TransportConnection {
    val isConnected: Boolean
    suspend fun sendControl(payload: ByteArray)
    suspend fun receiveControl(): ByteArray
    suspend fun close()
}

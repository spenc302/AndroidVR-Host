package com.androidvrhost.transport

/**
 * v0.1 placeholder. Planned: authenticated LAN discovery and reliable control
 * channel, with a separate low-latency media channel.
 */
class WifiTransport : HostTransport {
    override val kind = TransportKind.WIFI
    override suspend fun discover(): List<PeerInfo> = emptyList()
    override suspend fun connect(peer: PeerInfo): TransportConnection {
        throw UnsupportedOperationException("Wi-Fi transport is not implemented yet")
    }
}

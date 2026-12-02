package com.androidvrhost.transport

/**
 * v0.1 placeholder. USB networking must be implemented against a verified
 * Android/Quest USB topology; USB-C alone does not guarantee IP networking.
 */
class UsbTransport : HostTransport {
    override val kind = TransportKind.USB
    override suspend fun discover(): List<PeerInfo> = emptyList()
    override suspend fun connect(peer: PeerInfo): TransportConnection {
        throw UnsupportedOperationException("USB transport is not implemented yet")
    }
}

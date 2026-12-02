package com.androidvrhost.core

import com.androidvrhost.transport.TransportKind

data class SessionState(
    val state: State = State.IDLE,
    val transport: TransportKind? = null,
    val peerId: String? = null
) {
    enum class State { IDLE, DISCOVERING, CONNECTING, CONNECTED, STREAMING, DISCONNECTED, ERROR }
}

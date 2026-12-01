package com.urraihanx.onevpn.vpn

import com.urraihanx.onevpn.data.Server
import kotlinx.coroutines.flow.SharedFlow

/** Connection stage shown in the UI. IDLE means disconnected. */
enum class Stage { IDLE, PREPARING, CONNECTING, AUTHENTICATING, RECONNECTING, CONNECTED, DISCONNECTING }

/** Why the last attempt failed. Drives which recovery actions the UI offers. */
enum class ErrorKind { NONE, TIMEOUT, AUTH, PERMISSION, OTHER }

sealed interface EngineEvent {
    /**
     * @param intended true when the tunnel ended on purpose (Disconnect pressed in the
     * app or notification, auth failure), so it must not be auto-reconnected.
     */
    data class StageChanged(
        val stage: Stage,
        val detail: String = "",
        val intended: Boolean = false,
    ) : EngineEvent

    data class Traffic(
        val totalIn: Long,
        val totalOut: Long,
        val speedIn: Long,
        val speedOut: Long,
    ) : EngineEvent

    data class Failure(val message: String, val kind: ErrorKind = ErrorKind.OTHER) : EngineEvent
}

/** One VPN protocol backend. Implementations are driven by [VpnController]. */
interface VpnEngine {
    val events: SharedFlow<EngineEvent>

    /**
     * Starts a tunnel. The VPN permission has already been granted.
     * @throws IllegalArgumentException when the profile is invalid.
     */
    fun start(server: Server, config: String, username: String, password: String)

    /** Stops the tunnel. Safe to call at any time. */
    fun stop()
}

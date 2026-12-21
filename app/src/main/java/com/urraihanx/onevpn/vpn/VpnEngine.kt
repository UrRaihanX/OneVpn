package com.urraihanx.onevpn.vpn

import com.urraihanx.onevpn.data.ProxyType
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.data.SplitMode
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

/** Outbound proxy for the OpenVPN control and data channel. Only valid over TCP. */
data class ProxyConfig(
    val type: ProxyType,
    val host: String,
    val port: Int,
    val user: String = "",
    val password: String = "",
)

/** Per-connection settings the user chose. Both engines read only from here. */
data class TunnelOptions(
    /** Final resolver list after DNS precedence. Empty means keep what the server pushes. */
    val dns: List<String> = emptyList(),
    val splitMode: SplitMode = SplitMode.OFF,
    val splitApps: Set<String> = emptySet(),
    /** Keep private ranges (192.168/16, 10/8, 172.16/12) off the tunnel. */
    val allowLan: Boolean = false,
    /** 0 means automatic. */
    val mtu: Int = 0,
    val blockIpv6: Boolean = true,
    /** Keep the tun interface open while OpenVPN reconnects. */
    val persistTun: Boolean = false,
    val proxy: ProxyConfig? = null,
    /** Handshake timeout in seconds, also passed to OpenVPN as connect-timeout. */
    val connectTimeoutSec: Int = 25,
    val showSpeedInNotification: Boolean = true,
    /** WireGuard PersistentKeepalive in seconds when the profile omits it. 0 disables injection. */
    val wireGuardKeepaliveSec: Int = 25,
) {
    val splitActive: Boolean get() = splitMode != SplitMode.OFF && splitApps.isNotEmpty()
}

/** One VPN protocol backend. Implementations are driven by [VpnController]. */
interface VpnEngine {
    val events: SharedFlow<EngineEvent>

    /**
     * Starts a tunnel. The VPN permission has already been granted.
     * @throws IllegalArgumentException when the profile is invalid.
     */
    fun start(server: Server, config: String, username: String, password: String, options: TunnelOptions)

    /** Stops the tunnel. Safe to call at any time. */
    fun stop()
}

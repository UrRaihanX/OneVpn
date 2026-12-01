package com.urraihanx.onevpn.data

import kotlinx.serialization.Serializable

enum class VpnType(val label: String) {
    OPENVPN("OpenVPN"),
    WIREGUARD("WireGuard"),
}

/** One connectable endpoint, either synced from the server repo or imported by the user. */
@Serializable
data class Server(
    /** Stable id. For synced servers this is the config path in the data branch. */
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 0,
    val country: String = "Global",
    val countryCode: String = "UN",
    val flag: String = "🌐",
    val city: String = "",
    /** TCP, UDP or AUTO. */
    val transport: String = "AUTO",
    /** [VpnType] name. Stored as text so the cache survives enum changes. */
    val type: String = VpnType.OPENVPN.name,
    val configUrl: String = "",
    val source: String = "",
    val username: String = "",
    val password: String = "",
    val version: String = "0",
    val pingMs: Int? = null,
    val imported: Boolean = false,
) {
    val vpnType: VpnType
        get() = if (type == VpnType.WIREGUARD.name) VpnType.WIREGUARD else VpnType.OPENVPN

    val isPublicFree: Boolean
        get() = source.contains("vpngate", ignoreCase = true) ||
            id.contains("vpngate", ignoreCase = true)
}

data class SyncResult(
    val servers: List<Server>,
    val fromCache: Boolean,
    val warning: String?,
)

enum class ProtocolFilter { ALL, FASTEST, OPENVPN, WIREGUARD }

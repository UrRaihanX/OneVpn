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
    // Extra details published by the server repo (servers_meta.json). All optional.
    val continent: String = "",
    val continentCode: String = "",
    val region: String = "",
    val regionName: String = "",
    val isp: String = "",
    val org: String = "",
    val asn: String = "",
    val asName: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val timezone: String = "",
    val utcOffsetSeconds: Int? = null,
    val speedMbps: Double? = null,
    val mobile: Boolean? = null,
    val proxy: Boolean? = null,
    val hosting: Boolean? = null,
    val geoOk: Boolean? = null,
    val geoSource: String = "",
    val serverId: String = "",
    val dataUpdatedUnix: String = "",
    val configSha256: String = "",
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

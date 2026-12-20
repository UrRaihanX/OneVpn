package com.urraihanx.onevpn.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.vpn.VpnUiState
import kotlinx.coroutines.delay

private fun protocolText(s: Server): String =
    if (s.transport == "AUTO") s.vpnType.label else "${s.vpnType.label} ${s.transport}"

/** Live connection statistics. Works while idle too, with zeros and an empty graph. */
@Composable
fun StatsSheet(vpn: VpnUiState, shown: Server?, onDismiss: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(vpn.isConnected, vpn.connectedAtMs) {
        while (vpn.isConnected) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val seconds = if (vpn.isConnected && vpn.connectedAtMs > 0) (now - vpn.connectedAtMs) / 1000 else 0L

    AppSheet(stringResource(R.string.stats_title), onDismiss) { _ ->
        Column(
            Modifier.padding(horizontal = Space.xxl),
            verticalArrangement = Arrangement.spacedBy(Space.xl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FlagBox(shown?.flag ?: "🌐", size = 44.dp)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text(
                        shown?.country ?: stringResource(R.string.no_server_selected),
                        color = Ov.text,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (shown != null && shown.host.isNotBlank()) {
                        Text(
                            shown.host,
                            color = Ov.dim,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(Space.sm))
                if (vpn.isConnected) {
                    StatusPill(stringResource(R.string.status_protected), Ov.emerald)
                } else {
                    StatusPill(stringResource(R.string.status_not_protected), Ov.dim)
                }
            }

            Row(Modifier.fillMaxWidth()) {
                StatBlock(stringResource(R.string.stat_duration), formatDuration(seconds), Modifier.weight(1f))
                StatBlock(
                    stringResource(R.string.stat_protocol),
                    shown?.let { protocolText(it) } ?: "-",
                    Modifier.weight(1f),
                )
                StatBlock(
                    stringResource(R.string.stat_ping),
                    shown?.pingMs?.let { "$it ms" } ?: "-",
                    Modifier.weight(1f),
                )
            }

            Row(Modifier.fillMaxWidth()) {
                StatBlock(
                    stringResource(R.string.stat_download),
                    formatSpeed(vpn.speedIn),
                    Modifier.weight(1f),
                    labelColor = Ov.accent,
                    sub = stringResource(R.string.stat_downloaded) + " " + formatBytes(vpn.bytesIn),
                )
                StatBlock(
                    stringResource(R.string.stat_upload),
                    formatSpeed(vpn.speedOut),
                    Modifier.weight(1f),
                    labelColor = Ov.emerald,
                    sub = stringResource(R.string.stat_uploaded) + " " + formatBytes(vpn.bytesOut),
                )
            }

            Box(Modifier.fillMaxWidth().height(120.dp)) {
                SpeedGraph(
                    download = vpn.speedInHistory,
                    upload = vpn.speedOutHistory,
                    modifier = Modifier.fillMaxSize(),
                )
                if (vpn.speedInHistory.size < 2) {
                    Text(
                        stringResource(if (vpn.isConnected) R.string.stats_collecting else R.string.stats_idle),
                        color = Ov.faint,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            if (shown != null) {
                Column {
                    Text(
                        stringResource(R.string.server_details),
                        color = Ov.text,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(Space.xs))
                    RowDivider()
                    ServerInfoRows(shown)
                }
            }
            Spacer(Modifier.height(Space.sm))
        }
    }
}

/** Every detail known about [server]. Rows with no data are skipped. Shared by both sheets. */
@Composable
private fun ServerInfoRows(server: Server) {
    val unknown = stringResource(R.string.proto_auto)
    val rows = ArrayList<Triple<String, String, Boolean>>()
    fun add(label: String, value: String?, mono: Boolean = false) {
        if (!value.isNullOrBlank()) rows.add(Triple(label, value, mono))
    }

    add(
        stringResource(R.string.detail_country),
        server.country + server.countryCode.takeIf { it.isNotBlank() && it != "UN" }?.let { " ($it)" }.orEmpty(),
    )
    add(
        stringResource(R.string.detail_continent),
        server.continent.takeIf { it.isNotBlank() }
            ?.let { it + server.continentCode.takeIf { c -> c.isNotBlank() }?.let { c -> " ($c)" }.orEmpty() },
    )
    add(
        stringResource(R.string.detail_region),
        listOf(server.regionName, server.region.takeIf { it != server.regionName })
            .filter { !it.isNullOrBlank() }.joinToString(", "),
    )
    add(stringResource(R.string.detail_city), server.city)
    add(stringResource(R.string.detail_host), server.host, mono = true)
    add(stringResource(R.string.detail_protocol), server.vpnType.label)
    add(stringResource(R.string.detail_transport), if (server.transport == "AUTO") unknown else server.transport)
    if (server.port > 0) add(stringResource(R.string.detail_port), server.port.toString())

    // Latency keeps its signal bars, so it is drawn separately between the text rows.
    val latencyLabel = stringResource(R.string.detail_latency)
    val speedLabel = stringResource(R.string.detail_speed)
    val speedValue = server.speedMbps?.takeIf { it > 0.0 }
        ?.let { stringResource(R.string.detail_speed_value, String.format(java.util.Locale.US, "%.1f", it)) }
    add(speedLabel, speedValue)
    add(stringResource(R.string.detail_isp), server.isp)
    add(stringResource(R.string.detail_org), server.org.takeIf { it != server.isp })
    add(stringResource(R.string.detail_asn), server.asn)
    add(stringResource(R.string.detail_as_name), server.asName.takeIf { it.isNotBlank() && !server.asn.contains(it, ignoreCase = true) })
    val offset = server.utcOffsetSeconds?.let {
        val sign = if (it < 0) "-" else "+"
        val a = kotlin.math.abs(it)
        String.format(java.util.Locale.US, "UTC%s%02d:%02d", sign, a / 3600, a % 3600 / 60)
    }
    add(
        stringResource(R.string.detail_timezone),
        listOf(server.timezone, offset).filter { !it.isNullOrBlank() }.joinToString(" • "),
    )
    val lat = server.latitude
    val lon = server.longitude
    if (lat != null && lon != null) {
        add(
            stringResource(R.string.detail_coords),
            String.format(java.util.Locale.US, "%.4f, %.4f", lat, lon),
            mono = true,
        )
    }
    val kinds = buildList {
        if (server.hosting == true) add(stringResource(R.string.net_hosting))
        if (server.proxy == true) add(stringResource(R.string.net_proxy))
        if (server.mobile == true) add(stringResource(R.string.net_mobile))
    }
    add(stringResource(R.string.detail_network_type), kinds.joinToString(", "))
    add(stringResource(R.string.detail_source), server.source)
    add(stringResource(R.string.detail_geo_source), server.geoSource)
    add(stringResource(R.string.detail_server_id), server.serverId, mono = true)
    add(
        stringResource(R.string.detail_updated),
        server.dataUpdatedUnix.toLongOrNull()?.takeIf { it > 0 }?.let {
            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                .format(java.util.Date(it * 1000))
        },
    )

    var latencyDrawn = false
    rows.forEachIndexed { i, (label, value, mono) ->
        if (i > 0) RowDivider()
        DetailRow(label, value, mono)
        // Draw latency right after the transport/port group.
        if (!latencyDrawn && (label == stringResource(R.string.detail_port) ||
                (server.port <= 0 && label == stringResource(R.string.detail_transport)))
        ) {
            latencyDrawn = true
            RowDivider()
            LatencyRow(latencyLabel, server)
        }
    }
    if (!latencyDrawn) {
        if (rows.isNotEmpty()) RowDivider()
        LatencyRow(latencyLabel, server)
    }
}

@Composable
private fun LatencyRow(label: String, server: Server) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Ov.dim, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        SignalBars(server.pingMs)
        Spacer(Modifier.width(Space.sm))
        PingLabel(server.pingMs)
    }
}

@Composable
private fun DetailRow(label: String, value: String, mono: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Ov.dim, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(Space.lg))
        Text(
            value,
            color = Ov.text,
            style = if (mono) MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono) else MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Everything known about one server, with the actions that belong to it.
 * [onRemove] is non-null only for imported profiles.
 */
@Composable
fun ServerDetailsSheet(
    server: Server,
    connected: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    AppSheet(stringResource(R.string.server_details), onDismiss) { close ->
        Column(Modifier.padding(horizontal = Space.xxl)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FlagBox(server.flag, size = 52.dp)
                Spacer(Modifier.width(Space.lg))
                Column(Modifier.weight(1f)) {
                    Text(
                        server.country,
                        color = Ov.text,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        server.city.ifBlank { server.name },
                        color = Ov.dim,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (connected) StatusPill(stringResource(R.string.cd_connected), Ov.emerald)
            }

            Spacer(Modifier.height(Space.lg))
            RowDivider()
            ServerInfoRows(server)
            Spacer(Modifier.height(Space.xl))

            if (connected) {
                SecondaryButton(
                    label = stringResource(R.string.action_disconnect),
                    onClick = {
                        onDisconnect()
                        close()
                    },
                    icon = Icons.Filled.PowerSettingsNew,
                    color = Ov.alert,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                PrimaryButton(
                    label = stringResource(R.string.connect),
                    onClick = {
                        onConnect()
                        close()
                    },
                    icon = Icons.Filled.PowerSettingsNew,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (onRemove != null) {
                Spacer(Modifier.height(Space.md))
                SecondaryButton(
                    label = stringResource(R.string.remove_profile),
                    onClick = {
                        onRemove()
                        close()
                    },
                    icon = Icons.Filled.Delete,
                    color = Ov.alert,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(Space.lg))
        }
    }
}

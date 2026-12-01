package com.urraihanx.onevpn.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.data.ProtocolFilter
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.data.VpnType
import com.urraihanx.onevpn.vpn.VpnUiState

@Composable
fun ServersScreen(
    vpn: VpnUiState,
    list: ListState,
    vm: MainViewModel,
    onConnected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Servers", style = MaterialTheme.typography.headlineMedium, color = Ov.text)
                Text(
                    "${list.all.size} available",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ov.faint,
                )
            }
            if (list.syncing || list.pinging) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = Ov.cyan,
                )
                Spacer(Modifier.size(12.dp))
            }
            IconButton(onClick = {
                vm.sync()
                vm.pingAll()
            }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = Ov.cyan)
            }
        }

        FilterRow(list.filter, vm::setFilter)

        AnimatedContent(
            targetState = list.filter,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) },
            label = "serverList",
            modifier = Modifier.weight(1f),
        ) { filter ->
            val rows = list.visible
            if (rows.isEmpty()) {
                EmptyState(list, filter)
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(rows, key = { it.id }) { server ->
                        ServerRow(
                            server = server,
                            selected = server.id == (vpn.server?.id ?: list.selected?.id),
                            favorite = server.id in list.favorites,
                            onClick = {
                                vm.connect(server)
                                onConnected()
                            },
                            onFavorite = { vm.toggleFavorite(server) },
                            onRemove = if (server.imported) ({ vm.removeImported(server) }) else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterRow(current: ProtocolFilter, onSelect: (ProtocolFilter) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val items = listOf(
            ProtocolFilter.ALL to "All",
            ProtocolFilter.FASTEST to "Fastest",
            ProtocolFilter.OPENVPN to "OpenVPN",
            ProtocolFilter.WIREGUARD to "WireGuard",
        )
        for ((filter, label) in items) {
            FilterChip(
                selected = current == filter,
                onClick = { onSelect(filter) },
                label = { Text(label, style = MaterialTheme.typography.labelLarge) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = Ov.surface,
                    labelColor = Ov.dim,
                    selectedContainerColor = Ov.cyan.copy(alpha = 0.18f),
                    selectedLabelColor = Ov.cyan,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = current == filter,
                    borderColor = Ov.line,
                    selectedBorderColor = Ov.cyan.copy(alpha = 0.6f),
                ),
            )
        }
    }
}

@Composable
private fun EmptyState(list: ListState, filter: ProtocolFilter) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val text = when {
            list.syncing -> "Loading servers…"
            filter == ProtocolFilter.FASTEST -> "Pinging servers. Fastest ones appear here."
            filter == ProtocolFilter.WIREGUARD -> "No WireGuard servers yet. Import a .conf from Settings."
            else -> "No servers yet. Pull a refresh or import a profile."
        }
        Text(text, color = Ov.faint, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(32.dp))
    }
}

@Composable
private fun ServerRow(
    server: Server,
    selected: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = if (selected) Ov.raised else Ov.surface),
        border = BorderStroke(1.dp, if (selected) Ov.cyan.copy(alpha = 0.7f) else Ov.line),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(server.flag, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    server.country,
                    color = Ov.text,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    server.name,
                    color = Ov.faint,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProtocolBadge(server)
                    if (server.transport != "AUTO") {
                        Spacer(Modifier.size(6.dp))
                        Text(server.transport, color = Ov.faint, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            PingLabel(server.pingMs)
            IconButton(onClick = onFavorite) {
                Icon(
                    Icons.Filled.Star,
                    contentDescription = if (favorite) "Remove favorite" else "Add favorite",
                    tint = if (favorite) Ov.amber else Ov.line,
                )
            }
            if (onRemove != null) {
                IconButton(onClick = onRemove) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Remove imported profile",
                        tint = Ov.alert,
                    )
                }
            }
        }
    }
}

@Composable
fun ProtocolBadge(server: Server) {
    val wg = server.vpnType == VpnType.WIREGUARD
    val color = if (wg) Ov.emerald else Ov.cyan
    Box(
        Modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(server.vpnType.label, color = color, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun PingLabel(ms: Int?) {
    val color: Color = when {
        ms == null -> Ov.faint
        ms < 150 -> Ov.emerald
        ms < 400 -> Ov.amber
        else -> Ov.alert
    }
    Text(
        if (ms == null) "--" else "$ms ms",
        color = color,
        style = MaterialTheme.typography.labelLarge,
    )
}

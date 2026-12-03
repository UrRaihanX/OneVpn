package com.urraihanx.onevpn.ui

import androidx.compose.animation.AnimatedVisibility
import com.urraihanx.onevpn.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.data.VpnType
import com.urraihanx.onevpn.vpn.VpnUiState

private class CountryGroup(
    val key: String,
    val country: String,
    val flag: String,
    val servers: List<Server>,
)

private const val FAVORITES_KEY = "★ Favorites"

@Composable
fun LocationsScreen(
    vpn: VpnUiState,
    list: ListState,
    prefs: Prefs,
    vm: MainViewModel,
    onConnected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible = remember(list.servers, list.imported, list.query, list.transport, list.type, list.favoritesOnly, prefs.favorites) {
        list.visible(prefs.favorites)
    }
    val groups = remember(visible, prefs.favorites, list.query, list.favoritesOnly) {
        buildGroups(visible, prefs.favorites, showFavoritesGroup = list.query.isBlank() && !list.favoritesOnly)
    }
    val countryCount = remember(list.servers, list.imported) {
        list.all.filter { !it.imported }.map { it.country }.distinct().size
    }
    val searching = list.query.isNotBlank()
    val activeId = vpn.server?.id ?: prefs.selectedId

    Column(modifier.fillMaxSize()) {
        Header(
            total = list.all.size,
            countries = countryCount,
            busy = list.syncing || list.pinging,
            onPing = vm::pingAll,
            onSync = {
                vm.sync()
                vm.pingAll()
            },
        )

        SearchField(list.query, vm::setQuery)

        Spacer(Modifier.height(10.dp))

        TransportTabs(list.transport, vm::setTransport)

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (t in TypeFilter.entries) {
                SmallChip(selected = list.type == t, label = t.label) { vm.setType(t) }
            }
            SmallChip(selected = list.favoritesOnly, label = stringResource(R.string.favorites_only)) {
                vm.setFavoritesOnly(!list.favoritesOnly)
            }
        }

        if (groups.isEmpty()) {
            EmptyState(list)
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(groups, key = { it.key }) { group ->
                    CountryCard(
                        group = group,
                        expanded = searching || list.expandedCountry == group.key,
                        activeId = activeId,
                        connectedId = if (vpn.isConnected) vpn.server?.id else null,
                        favorites = prefs.favorites,
                        onToggle = { vm.toggleCountry(group.key) },
                        onPick = { server ->
                            vm.connect(server)
                            onConnected()
                        },
                        onFavorite = vm::toggleFavorite,
                        onRemove = vm::removeImported,
                    )
                }
            }
        }
    }
}

private fun buildGroups(visible: List<Server>, favorites: Set<String>, showFavoritesGroup: Boolean): List<CountryGroup> {
    val byPing = compareBy<Server> { it.pingMs ?: Int.MAX_VALUE }.thenBy { it.city.lowercase() }.thenBy { it.name }
    val countries = visible
        .groupBy { it.country }
        .map { (country, servers) ->
            CountryGroup(country, country, servers.first().flag, servers.sortedWith(byPing))
        }
        .sortedWith(compareByDescending<CountryGroup> { it.country == "Imported" }.thenBy { it.country.lowercase() })
    val favs = visible.filter { it.id in favorites }
    return if (showFavoritesGroup && favs.isNotEmpty()) {
        listOf(CountryGroup(FAVORITES_KEY, "Favorites", "⭐", favs.sortedWith(byPing))) + countries
    } else {
        countries
    }
}

@Composable
private fun Header(total: Int, countries: Int, busy: Boolean, onPing: () -> Unit, onSync: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.tab_locations), style = MaterialTheme.typography.headlineMedium, color = Ov.text)
            Text(
                "$total ${if (total == 1) "server" else "servers"} in $countries ${if (countries == 1) "country" else "countries"}",
                style = MaterialTheme.typography.bodyMedium,
                color = Ov.dim,
            )
        }
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = Ov.accent,
            )
            Spacer(Modifier.size(8.dp))
        }
        IconButton(onClick = onPing) {
            Icon(Icons.Filled.Speed, contentDescription = stringResource(R.string.cd_test_latency), tint = Ov.text)
        }
        IconButton(onClick = onSync) {
            Icon(Icons.Filled.Sync, contentDescription = stringResource(R.string.cd_refresh_servers), tint = Ov.text)
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.search_locations), color = Ov.faint) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Ov.dim) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_search), tint = Ov.dim)
                }
            }
        },
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Ov.text,
            unfocusedTextColor = Ov.text,
            focusedContainerColor = Ov.surface,
            unfocusedContainerColor = Ov.surface,
            focusedBorderColor = Ov.accent,
            unfocusedBorderColor = Ov.line,
            cursorColor = Ov.accent,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    )
}

@Composable
private fun TransportTabs(current: TransportFilter, onSelect: (TransportFilter) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .border(1.dp, Ov.line, RoundedCornerShape(14.dp))
            .background(Ov.surface, RoundedCornerShape(14.dp))
            .padding(4.dp),
    ) {
        for (t in TransportFilter.entries) {
            val selected = t == current
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .background(if (selected) Ov.accent.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(10.dp))
                    .border(1.dp, if (selected) Ov.accent else Color.Transparent, RoundedCornerShape(10.dp))
                    .clickable { onSelect(t) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    t.label,
                    color = if (selected) Ov.accent else Ov.dim,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun SmallChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Ov.surface,
            labelColor = Ov.dim,
            selectedContainerColor = Ov.accent.copy(alpha = 0.16f),
            selectedLabelColor = Ov.accent,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = Ov.line,
            selectedBorderColor = Ov.accent.copy(alpha = 0.7f),
        ),
    )
}

@Composable
private fun EmptyState(list: ListState) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val text = when {
            list.syncing && list.all.isEmpty() -> "Loading servers…"
            list.all.isEmpty() -> "No servers yet. Tap the refresh icon, or import a profile in Settings."
            list.favoritesOnly -> "No favorites match. Tap the star on a server to add one."
            else -> "No servers match these filters."
        }
        Text(
            text,
            color = Ov.faint,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(32.dp),
        )
    }
}

@Composable
private fun CountryCard(
    group: CountryGroup,
    expanded: Boolean,
    activeId: String?,
    connectedId: String?,
    favorites: Set<String>,
    onToggle: () -> Unit,
    onPick: (Server) -> Unit,
    onFavorite: (Server) -> Unit,
    onRemove: (Server) -> Unit,
) {
    val holdsActive = group.servers.any { it.id == activeId } && group.key != FAVORITES_KEY
    Card(
        colors = CardDefaults.cardColors(containerColor = Ov.surface),
        border = BorderStroke(1.dp, if (expanded || holdsActive) Ov.accent.copy(alpha = 0.55f) else Ov.line),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(group.flag, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.size(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(group.country, color = Ov.text, style = MaterialTheme.typography.titleMedium)
                    val n = group.servers.size
                    Text(
                        "$n ${if (n == 1) "server" else "servers"}",
                        color = Ov.dim,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = if (expanded) Ov.accent else Ov.dim,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    for (server in group.servers) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Ov.line))
                        ServerRow(
                            server = server,
                            active = server.id == activeId,
                            connected = server.id == connectedId,
                            favorite = server.id in favorites,
                            onClick = { onPick(server) },
                            onFavorite = { onFavorite(server) },
                            onRemove = if (server.imported) ({ onRemove(server) }) else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerRow(
    server: Server,
    active: Boolean,
    connected: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (active) Ov.accent.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(server.flag, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    server.city.ifBlank { server.country },
                    color = Ov.text,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (connected) {
                    Spacer(Modifier.size(8.dp))
                    Box(Modifier.size(8.dp).background(Ov.emerald, RoundedCornerShape(50)))
                }
            }
            Text(
                if (server.host.isNotBlank()) server.host else server.name,
                color = Ov.dim,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (server.transport != "AUTO") {
                    Text(server.transport, color = Ov.faint, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.size(8.dp))
                }
                if (server.vpnType == VpnType.WIREGUARD) ProtocolBadge(server)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            SignalBars(server.pingMs)
            PingLabel(server.pingMs)
        }
        IconButton(onClick = onFavorite) {
            Icon(
                if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                contentDescription = if (favorite) "Remove favorite" else "Add favorite",
                tint = if (favorite) Ov.amber else Ov.dim,
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_remove_profile), tint = Ov.alert)
            }
        }
    }
}

@Composable
fun ProtocolBadge(server: Server) {
    val wg = server.vpnType == VpnType.WIREGUARD
    val color = if (wg) Ov.emerald else Ov.accent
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
    val color = when {
        ms == null -> Ov.faint
        ms < 150 -> Ov.emerald
        ms < 400 -> Ov.amber
        else -> Ov.alert
    }
    Text(
        if (ms == null) "— ms" else "$ms ms",
        color = color,
        style = MaterialTheme.typography.labelLarge,
    )
}

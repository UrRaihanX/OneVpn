package com.urraihanx.onevpn.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.R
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

@Composable
private fun serversText(n: Int): String =
    LocalContext.current.resources.getQuantityString(R.plurals.servers_count, n, n)

@Composable
private fun countriesText(n: Int): String =
    LocalContext.current.resources.getQuantityString(R.plurals.countries_count, n, n)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationsScreen(
    vpn: VpnUiState,
    list: ListState,
    prefs: Prefs,
    vm: MainViewModel,
    onConnected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible = remember(list.servers, list.imported, list.query, list.transport, list.type) {
        list.visible()
    }
    val groups = remember(visible) { buildGroups(visible) }
    val countryCount = remember(list.servers, list.imported) {
        list.all.filter { !it.imported }.map { it.country }.distinct().size
    }
    val searching = list.query.isNotBlank()
    val activeId = vpn.server?.id ?: prefs.selectedId
    val connectedId = if (vpn.isConnected) vpn.server?.id else null
    val openGroup = if (searching) null else groups.firstOrNull { it.key == list.expandedCountry }

    var showFilters by rememberSaveable { mutableStateOf(false) }
    var detailsId by rememberSaveable { mutableStateOf<String?>(null) }
    val filtersActive = list.transport != TransportFilter.ALL || list.type != TypeFilter.ANY

    val inMs = motionMs(Motion.base)
    val outMs = motionMs(Motion.fast)

    Column(modifier.fillMaxSize()) {
        if (openGroup != null) {
            CountryHeader(
                group = openGroup,
                onBack = { vm.toggleCountry(openGroup.key) },
            )
        } else {
            Header(
                total = list.all.size,
                countries = countryCount,
                busy = list.syncing || list.pinging,
                filtersActive = filtersActive,
                onFilters = { showFilters = !showFilters },
                onPing = vm::pingAll,
            )
        }

        SearchField(list.query, vm::setQuery)

        Reveal(visible = showFilters) {
            Column(Modifier.padding(horizontal = Space.lg, vertical = Space.xs)) {
                Spacer(Modifier.height(Space.sm))
                SegmentedControl(
                    options = listOf(stringResource(R.string.filter_all), "UDP", "TCP"),
                    selectedIndex = TransportFilter.entries.indexOf(list.transport),
                    onSelect = { vm.setTransport(TransportFilter.entries[it]) },
                )
                Spacer(Modifier.height(Space.sm))
                SegmentedChips(
                    options = TypeFilter.entries.map {
                        if (it == TypeFilter.ANY) stringResource(R.string.filter_any) else it.label
                    },
                    selectedIndex = TypeFilter.entries.indexOf(list.type),
                    onSelect = { vm.setType(TypeFilter.entries[it]) },
                )
            }
        }

        Spacer(Modifier.height(Space.sm))

        PullToRefreshBox(
            isRefreshing = list.syncing,
            onRefresh = {
                vm.sync()
                vm.pingAll()
            },
            modifier = Modifier.fillMaxSize(),
        ) {
        when {
            list.syncing && list.all.isEmpty() -> SkeletonRows()
            groups.isEmpty() -> NoResults(list, onRefresh = {
                vm.sync()
                vm.pingAll()
            })
            searching -> ServerList(
                servers = visible.sortedWith(compareBy<Server> { it.pingMs ?: Int.MAX_VALUE }.thenBy { it.country }),
                showCountry = true,
                activeId = activeId,
                connectedId = connectedId,
                onPick = {
                    vm.connect(it)
                    onConnected()
                },
                onDetails = { detailsId = it.id },
            )
            else -> AnimatedContent(
                targetState = openGroup?.key,
                transitionSpec = {
                    if (targetState != null) {
                        (fadeIn(tween(inMs)) + slideInHorizontally(tween(inMs)) { it / 6 }) togetherWith
                            (fadeOut(tween(outMs)) + slideOutHorizontally(tween(outMs)) { -it / 6 })
                    } else {
                        (fadeIn(tween(inMs)) + slideInHorizontally(tween(inMs)) { -it / 6 }) togetherWith
                            (fadeOut(tween(outMs)) + slideOutHorizontally(tween(outMs)) { it / 6 })
                    }
                },
                label = "locationsLevel",
                modifier = Modifier.fillMaxSize(),
            ) { key ->
                val group = groups.firstOrNull { it.key == key }
                if (group == null) {
                    LazyColumn(
                        contentPadding = PaddingValues(start = Space.lg, end = Space.lg, top = Space.xs, bottom = Space.xxl),
                        verticalArrangement = Arrangement.spacedBy(Space.sm),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(groups, key = { it.key }) { g ->
                            CountryRow(
                                group = g,
                                holdsActive = g.servers.any { it.id == activeId },
                                holdsConnected = g.servers.any { it.id == connectedId },
                                onClick = { vm.toggleCountry(g.key) },
                            )
                        }
                    }
                } else {
                    ServerList(
                        servers = group.servers,
                        showCountry = false,
                        activeId = activeId,
                        connectedId = connectedId,
                                onPick = {
                            vm.connect(it)
                            onConnected()
                        },
                                onDetails = { detailsId = it.id },
                    )
                }
            }
        }
        }
    }

    val detailServer = detailsId?.let { id -> list.all.firstOrNull { it.id == id } }
    if (detailServer != null) {
        ServerDetailsSheet(
            server = detailServer,
            connected = detailServer.id == connectedId,
            onConnect = {
                vm.connect(detailServer)
                onConnected()
            },
            onDisconnect = { vm.controller.disconnect() },
            onRemove = if (detailServer.imported) ({ vm.removeImported(detailServer) }) else null,
            onDismiss = { detailsId = null },
        )
    }
}

private fun buildGroups(visible: List<Server>): List<CountryGroup> {
    val byPing = compareBy<Server> { it.pingMs ?: Int.MAX_VALUE }.thenBy { it.city.lowercase() }.thenBy { it.name }
    return visible
        .groupBy { it.country }
        .map { (country, servers) ->
            CountryGroup(country, country, servers.first().flag, servers.sortedWith(byPing))
        }
        .sortedWith(compareByDescending<CountryGroup> { it.country == "Imported" }.thenBy { it.country.lowercase() })
}

// ---- headers and search ---------------------------------------------------------

@Composable
private fun Header(
    total: Int,
    countries: Int,
    busy: Boolean,
    filtersActive: Boolean,
    onFilters: () -> Unit,
    onPing: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = Space.gutter, end = Space.sm, top = Space.md, bottom = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.tab_locations), style = MaterialTheme.typography.headlineLarge, color = Ov.text)
            Text(
                stringResource(R.string.locations_summary, serversText(total), countriesText(countries)),
                style = MaterialTheme.typography.bodyMedium,
                color = Ov.dim,
            )
        }
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(IconSize.md),
                strokeWidth = 2.dp,
                color = Ov.accent,
            )
            Spacer(Modifier.width(Space.sm))
        }
        IconButton(onClick = onFilters) {
            if (filtersActive) {
                BadgedBox(badge = { Badge(containerColor = Ov.accent) }) {
                    Icon(Icons.Filled.Tune, contentDescription = stringResource(R.string.cd_filters), tint = Ov.text)
                }
            } else {
                Icon(Icons.Filled.Tune, contentDescription = stringResource(R.string.cd_filters), tint = Ov.text)
            }
        }
        IconButton(onClick = onPing) {
            Icon(Icons.Filled.Speed, contentDescription = stringResource(R.string.cd_test_latency), tint = Ov.text)
        }
    }
}

@Composable
private fun CountryHeader(group: CountryGroup, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = Space.sm, end = Space.gutter, top = Space.md, bottom = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.loc_back), tint = Ov.text)
        }
        Column(Modifier.weight(1f)) {
            Text(
                group.country,
                style = MaterialTheme.typography.headlineMedium,
                color = Ov.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(serversText(group.servers.size), style = MaterialTheme.typography.bodyMedium, color = Ov.dim)
        }
        FlagBox(group.flag, size = 40.dp)
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        interactionSource = source,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ov.text),
        cursorBrush = SolidColor(Ov.accent),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg),
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(OvShape.pill)
                    .background(Ov.surface)
                    .border(1.dp, if (focused) Ov.accent else Ov.faint, OvShape.pill)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = Ov.dim)
                Spacer(Modifier.width(Space.md))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            stringResource(R.string.search_locations),
                            color = Ov.faint,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    inner()
                }
                if (query.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(OvShape.pill)
                            .clickable(role = Role.Button) { onChange("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_clear_search),
                            tint = Ov.dim,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        },
    )
}

// ---- lists ------------------------------------------------------------------------

@Composable
private fun CountryRow(
    group: CountryGroup,
    holdsActive: Boolean,
    holdsConnected: Boolean,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val scale = rememberPressScale(source, 0.985f)
    val best = group.servers.mapNotNull { it.pingMs }.minOrNull()
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(OvShape.lg)
            .background(Ov.surface)
            .then(if (holdsActive) Modifier.border(1.dp, Ov.accent.copy(alpha = Tint.border), OvShape.lg) else Modifier)
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlagBox(group.flag, size = 44.dp)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    group.country,
                    color = Ov.text,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (holdsConnected) {
                    Spacer(Modifier.width(Space.sm))
                    Box(Modifier.size(8.dp).background(Ov.emerald, OvShape.pill))
                }
            }
            Text(
                serversText(group.servers.size),
                color = Ov.dim,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (best != null) {
            Text(stringResource(R.string.fastest_ping, best), color = Ov.dim, style = OvType.numericSmall)
            Spacer(Modifier.width(Space.xs))
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Ov.faint)
    }
}

@Composable
private fun ServerList(
    servers: List<Server>,
    showCountry: Boolean,
    activeId: String?,
    connectedId: String?,
    onPick: (Server) -> Unit,
    onDetails: (Server) -> Unit,
) {
    val animate = LocalAnimations.current
    LazyColumn(
        contentPadding = PaddingValues(start = Space.lg, end = Space.lg, top = Space.xs, bottom = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.sm),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(servers, key = { it.id }) { server ->
            Box(
                if (animate) {
                    Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                } else {
                    Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
                },
            ) {
                ServerRow(
                    server = server,
                    showCountry = showCountry,
                    active = server.id == activeId,
                    connected = server.id == connectedId,
                    onClick = { onPick(server) },
                    onDetails = { onDetails(server) },
                )
            }
        }
    }
}

@Composable
private fun ServerRow(
    server: Server,
    showCountry: Boolean,
    active: Boolean,
    connected: Boolean,
    onClick: () -> Unit,
    onDetails: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val scale = rememberPressScale(source, 0.985f)
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(OvShape.lg)
            .background(if (active) Ov.accent.copy(alpha = Tint.soft).compositeOver(Ov.surface) else Ov.surface)
            .border(1.dp, if (active) Ov.accent.copy(alpha = Tint.border) else Ov.line, OvShape.lg)
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = Space.lg, top = Space.xs, bottom = Space.xs, end = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showCountry) {
            FlagBox(server.flag, size = 36.dp)
            Spacer(Modifier.width(Space.md))
        }
        Column(Modifier.weight(1f).padding(vertical = Space.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    server.city.ifBlank { server.name },
                    color = Ov.text,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (connected) {
                    Spacer(Modifier.width(Space.sm))
                    Box(Modifier.size(8.dp).background(Ov.emerald, OvShape.pill))
                }
            }
            Row(Modifier.padding(top = Space.xxs), verticalAlignment = Alignment.CenterVertically) {
                if (showCountry) {
                    Text(
                        server.country,
                        color = Ov.dim,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(Space.sm))
                }
                if (server.transport != "AUTO") {
                    Text(server.transport, color = Ov.dim, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(Space.sm))
                }
                if (server.vpnType == VpnType.WIREGUARD) ProtocolBadge(server)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            SignalBars(server.pingMs)
            PingLabel(server.pingMs)
        }
        IconButton(onClick = onDetails) {
            Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.server_details), tint = Ov.dim)
        }
    }
}

@Composable
private fun NoResults(list: ListState, onRefresh: () -> Unit) {
    when {
        list.all.isEmpty() -> EmptyState(
            icon = Icons.Filled.Public,
            title = stringResource(R.string.empty_none_title),
            body = stringResource(R.string.empty_none_body),
            actionLabel = stringResource(R.string.action_refresh),
            onAction = onRefresh,
        )
        else -> EmptyState(
            icon = Icons.Filled.SearchOff,
            title = stringResource(R.string.empty_filter_title),
            body = stringResource(R.string.empty_filter_body),
        )
    }
}

// ---- small shared pieces ---------------------------------------------------------

@Composable
fun ProtocolBadge(server: Server) {
    val wg = server.vpnType == VpnType.WIREGUARD
    val color = if (wg) Ov.emerald else Ov.accent
    Box(
        Modifier
            .background(color.copy(alpha = Tint.soft), OvShape.sm)
            .padding(horizontal = Space.sm - 1.dp, vertical = Space.xxs),
    ) {
        Text(server.vpnType.label, color = color.onTint(), style = MaterialTheme.typography.labelSmall)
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
        if (ms == null) "- ms" else "$ms ms",
        color = color,
        style = OvType.numericSmall,
    )
}

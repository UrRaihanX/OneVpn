package com.urraihanx.onevpn.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.urraihanx.onevpn.OneVpnApp
import com.urraihanx.onevpn.data.DNS_CUSTOM
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.data.SessionRecord
import com.urraihanx.onevpn.data.SplitMode
import com.urraihanx.onevpn.data.ThemeMode
import com.urraihanx.onevpn.data.TransportPreference
import com.urraihanx.onevpn.data.VpnPreference
import com.urraihanx.onevpn.data.VpnType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TransportFilter(val label: String) { ALL("ALL"), UDP("UDP"), TCP("TCP") }

enum class TypeFilter(val label: String) { ANY("Any"), OPENVPN("OpenVPN"), WIREGUARD("WireGuard") }

class AppInfo(val label: String, val packageName: String, val icon: ImageBitmap)

data class ListState(
    val servers: List<Server> = emptyList(),
    val imported: List<Server> = emptyList(),
    val syncing: Boolean = false,
    val pinging: Boolean = false,
    val message: String? = null,

    // Locations filters
    val query: String = "",
    val transport: TransportFilter = TransportFilter.ALL,
    val type: TypeFilter = TypeFilter.ANY,
    val favoritesOnly: Boolean = false,
    val expandedCountry: String? = null,

    /** Settings that only apply on connect changed while a tunnel is up. */
    val pendingReconnect: Boolean = false,

    val apps: List<AppInfo> = emptyList(),
    val appsLoading: Boolean = false,
) {
    val all: List<Server> get() = imported + servers

    fun selected(selectedId: String?): Server? =
        all.firstOrNull { it.id == selectedId } ?: all.firstOrNull()

    /** Servers that pass the Locations search and filters. */
    fun visible(favorites: Set<String>): List<Server> {
        val q = query.trim().lowercase()
        return all.filter { s ->
            val transportOk = when (transport) {
                TransportFilter.ALL -> true
                TransportFilter.UDP -> s.transport == "UDP"
                TransportFilter.TCP -> s.transport == "TCP"
            }
            val typeOk = when (type) {
                TypeFilter.ANY -> true
                TypeFilter.OPENVPN -> s.vpnType == VpnType.OPENVPN
                TypeFilter.WIREGUARD -> s.vpnType == VpnType.WIREGUARD
            }
            val favOk = !favoritesOnly || s.id in favorites
            val queryOk = q.isEmpty() ||
                s.country.lowercase().contains(q) ||
                s.city.lowercase().contains(q) ||
                s.name.lowercase().contains(q) ||
                s.host.lowercase().contains(q)
            transportOk && typeOk && favOk && queryOk
        }
    }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val oneVpn = app as OneVpnApp
    private val repo = oneVpn.repository
    private val settings = oneVpn.settings
    val controller = oneVpn.controller
    val prefs: StateFlow<Prefs> = settings.prefs
    val history: StateFlow<List<SessionRecord>> = oneVpn.history.sessions

    private val _list = MutableStateFlow(
        ListState(
            servers = repo.loadCached(),
            imported = repo.loadImported(),
            transport = when (settings.prefs.value.transportPreference) {
                TransportPreference.UDP -> TransportFilter.UDP
                TransportPreference.TCP -> TransportFilter.TCP
                TransportPreference.AUTO -> TransportFilter.ALL
            },
            type = when (settings.prefs.value.vpnPreference) {
                VpnPreference.OPENVPN -> TypeFilter.OPENVPN
                VpnPreference.WIREGUARD -> TypeFilter.WIREGUARD
                VpnPreference.AUTO -> TypeFilter.ANY
            },
        ),
    )
    val list: StateFlow<ListState> = _list.asStateFlow()

    private var pingJob: Job? = null
    private var appsJob: Job? = null

    init {
        sync()
        // Once the tunnel is down there is nothing left to reconnect.
        viewModelScope.launch {
            controller.state.collect { s ->
                if (s.isIdle && _list.value.pendingReconnect) _list.update { it.copy(pendingReconnect = false) }
            }
        }
    }

    // ---- list and filters -------------------------------------------------

    fun sync() {
        if (_list.value.syncing) return
        _list.update { it.copy(syncing = true) }
        viewModelScope.launch {
            val result = repo.sync()
            _list.update { it.copy(servers = result.servers, syncing = false, message = result.warning) }
            settings.update { it.copy(lastSyncMillis = System.currentTimeMillis()) }
            if (result.servers.isNotEmpty() && result.servers.none { it.pingMs != null }) pingAll()
        }
    }

    fun setQuery(q: String) = _list.update { it.copy(query = q) }
    fun setTransport(t: TransportFilter) = _list.update { it.copy(transport = t) }
    fun setType(t: TypeFilter) = _list.update { it.copy(type = t) }
    fun setFavoritesOnly(on: Boolean) = _list.update { it.copy(favoritesOnly = on) }

    fun toggleCountry(country: String) =
        _list.update { it.copy(expandedCountry = if (it.expandedCountry == country) null else country) }

    fun select(server: Server) = settings.update { it.copy(selectedId = server.id) }

    fun toggleFavorite(server: Server) = settings.update {
        val next = it.favorites.toMutableSet()
        if (!next.add(server.id)) next.remove(server.id)
        it.copy(favorites = next)
    }

    fun consumeMessage() = _list.update { it.copy(message = null) }

    // ---- ping and Smart Fastest ------------------------------------------

    /** TCP-pings every server in batches of 4 and stores the result in the list. */
    fun pingAll() {
        if (pingJob?.isActive == true) return
        _list.update { it.copy(pinging = true) }
        pingJob = viewModelScope.launch {
            try {
                for (batch in _list.value.all.chunked(PING_BATCH)) {
                    val results = batch.map { s -> async { s.id to repo.ping(s) } }.awaitAll()
                    val byId = results.toMap()
                    _list.update { st ->
                        st.copy(
                            servers = st.servers.map { s -> if (s.id in byId) s.copy(pingMs = byId[s.id]) else s },
                            imported = st.imported.map { s -> if (s.id in byId) s.copy(pingMs = byId[s.id]) else s },
                        )
                    }
                }
            } finally {
                _list.update { it.copy(pinging = false) }
            }
        }
    }

    /**
     * Pings if needed, then connects to the lowest-latency server that matches the
     * Protocol settings. When nothing in that pool answers, the best overall wins.
     */
    fun connectFastest() {
        viewModelScope.launch {
            if (_list.value.all.none { it.pingMs != null }) {
                _list.update { it.copy(message = "Finding the fastest server…") }
                pingAll()
                pingJob?.join()
                _list.update { it.copy(message = null) }
            }
            val p = settings.prefs.value
            val all = _list.value.all.filter { it.pingMs != null }
            val preferred = all.filter { s ->
                val typeOk = when (p.vpnPreference) {
                    VpnPreference.AUTO -> true
                    VpnPreference.OPENVPN -> s.vpnType == VpnType.OPENVPN
                    VpnPreference.WIREGUARD -> s.vpnType == VpnType.WIREGUARD
                }
                val transportOk = when (p.transportPreference) {
                    TransportPreference.AUTO -> true
                    TransportPreference.UDP -> s.transport == "UDP"
                    TransportPreference.TCP -> s.transport == "TCP"
                }
                typeOk && transportOk
            }
            val best = preferred.minByOrNull { it.pingMs!! } ?: all.minByOrNull { it.pingMs!! }
            if (best == null) {
                _list.update { it.copy(message = "No reachable server found. Check your connection.") }
                return@launch
            }
            if (preferred.isEmpty() && (p.vpnPreference != VpnPreference.AUTO || p.transportPreference != TransportPreference.AUTO)) {
                _list.update { it.copy(message = "Nothing reachable matched your Protocol settings. Using the best overall.") }
            }
            select(best)
            controller.connect(best)
        }
    }

    fun connect(server: Server) {
        select(server)
        controller.connect(server)
    }

    fun reconnectNow() {
        _list.update { it.copy(pendingReconnect = false) }
        controller.reconnect()
    }

    // ---- import -----------------------------------------------------------

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            try {
                val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    ?: "Imported profile"
                val text = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: throw IllegalArgumentException("Could not open the file.")
                val server = repo.importConfig(name, text)
                _list.update {
                    it.copy(
                        imported = repo.loadImported(),
                        message = "Imported ${server.name} (${server.vpnType.label}).",
                    )
                }
                select(server)
            } catch (e: IllegalArgumentException) {
                _list.update { it.copy(message = e.message ?: "Import failed.") }
            } catch (e: Exception) {
                _list.update { it.copy(message = "Import failed: ${e.message ?: "unknown error"}") }
            }
        }
    }

    fun removeImported(server: Server) {
        viewModelScope.launch {
            repo.removeImported(server.id)
            _list.update { it.copy(imported = repo.loadImported()) }
        }
    }

    // ---- settings: general ------------------------------------------------

    fun setAutoReconnect(enabled: Boolean) = settings.update { it.copy(autoReconnect = enabled) }

    fun setVpnPreference(v: VpnPreference) = settings.update { it.copy(vpnPreference = v) }

    fun setTransportPreference(t: TransportPreference) = settings.update { it.copy(transportPreference = t) }

    fun setTheme(mode: ThemeMode) = settings.update { it.copy(theme = mode) }

    fun setAccent(key: String) = settings.update { it.copy(accent = key) }

    fun setAnimations(on: Boolean) = settings.update { it.copy(animations = on) }

    // ---- settings: DNS and split tunneling (apply on next connect) --------

    fun setDnsMode(mode: String) {
        settings.update { it.copy(dnsMode = mode) }
        tunnelSettingChanged()
    }

    /** Saves and activates custom resolvers. The caller has already validated them. */
    fun applyCustomDns(primary: String, secondary: String) {
        settings.update { it.copy(dnsMode = DNS_CUSTOM, customDns1 = primary.trim(), customDns2 = secondary.trim()) }
        tunnelSettingChanged()
        _list.update { it.copy(message = "Custom DNS saved.") }
    }

    fun setSplitMode(mode: SplitMode) {
        settings.update { it.copy(splitMode = mode) }
        tunnelSettingChanged()
    }

    fun toggleSplitApp(packageName: String) {
        settings.update {
            val next = it.splitApps.toMutableSet()
            if (!next.add(packageName)) next.remove(packageName)
            it.copy(splitApps = next)
        }
        tunnelSettingChanged()
    }

    fun clearSplitApps() {
        settings.update { it.copy(splitApps = emptySet()) }
        tunnelSettingChanged()
    }

    private fun tunnelSettingChanged() {
        if (!controller.state.value.isIdle) _list.update { it.copy(pendingReconnect = true) }
    }

    /** Lists launchable apps (without this one) for the split tunneling picker. */
    fun loadApps() {
        if (_list.value.apps.isNotEmpty() || appsJob?.isActive == true) return
        _list.update { it.copy(appsLoading = true) }
        appsJob = viewModelScope.launch {
            val apps = withContext(Dispatchers.Default) {
                val ctx = getApplication<Application>()
                val pm = ctx.packageManager
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(launcher, 0)
                    .asSequence()
                    .map { it.activityInfo.packageName }
                    .distinct()
                    .filter { it != ctx.packageName }
                    .mapNotNull { pkg ->
                        runCatching {
                            val info = pm.getApplicationInfo(pkg, 0)
                            AppInfo(
                                label = pm.getApplicationLabel(info).toString(),
                                packageName = pkg,
                                icon = pm.getApplicationIcon(info).toBitmap(72, 72).asImageBitmap(),
                            )
                        }.getOrNull()
                    }
                    .sortedBy { it.label.lowercase() }
                    .toList()
            }
            _list.update { it.copy(apps = apps, appsLoading = false) }
        }
    }

    fun clearHistory() = oneVpn.history.clear()

    private companion object {
        const val PING_BATCH = 4
    }
}

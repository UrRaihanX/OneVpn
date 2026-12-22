package com.urraihanx.onevpn.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.urraihanx.onevpn.OneVpnApp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.LeakTestResult
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.Server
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
    val expandedCountry: String? = null,
) {
    val all: List<Server> get() = imported + servers

    fun selected(selectedId: String?): Server? =
        all.firstOrNull { it.id == selectedId } ?: all.firstOrNull()

    /** Servers that pass the Locations search and filters. */
    fun visible(): List<Server> {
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
            val queryOk = q.isEmpty() ||
                s.country.lowercase().contains(q) ||
                s.city.lowercase().contains(q) ||
                s.name.lowercase().contains(q) ||
                s.host.lowercase().contains(q)
            transportOk && typeOk && queryOk
        }
    }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val oneVpn = app as OneVpnApp
    private val repo = oneVpn.repository
    private val settings = oneVpn.settings
    val controller = oneVpn.controller
    val prefs: StateFlow<Prefs> = settings.prefs

    private val _list = MutableStateFlow(
        ListState(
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

    private val _leakTest = MutableStateFlow(LeakTestResult())
    val leakTest: StateFlow<LeakTestResult> = _leakTest.asStateFlow()

    private var pingJob: Job? = null
    private var leakJob: Job? = null
    private var quickConnectJob: Job? = null

    init {
        viewModelScope.launch {
            val (cached, imported) = withContext(Dispatchers.IO) {
                repo.loadCached() to repo.loadImported()
            }
            _list.update { it.copy(servers = cached, imported = imported) }
            // Auto-Refresh off: only fetch when there is nothing to show yet.
            val p = settings.current
            val stale = System.currentTimeMillis() - p.lastSyncMillis > REFRESH_AFTER_MS
            if ((cached.isEmpty() && imported.isEmpty()) || (p.autoRefreshServers && stale)) sync()
        }
        viewModelScope.launch { oneVpn.updates.autoCheck() }
    }

    /** Called once per cold start of the Activity. */
    fun onAppLaunched() {
        if (settings.current.autoConnectOnLaunch) controller.connectPreferred(reason = "app launch")
    }

    // ---- list and filters -------------------------------------------------

    fun sync(pingAfter: Boolean = false) {
        if (_list.value.syncing) return
        _list.update { it.copy(syncing = true) }
        viewModelScope.launch {
            val result = repo.sync()
            _list.update { it.copy(servers = result.servers, syncing = false, message = result.warning) }
            settings.update { it.copy(lastSyncMillis = System.currentTimeMillis()) }
            if (result.servers.isNotEmpty() && (pingAfter || result.servers.none { it.pingMs != null })) {
                pingAll()
            }
        }
    }

    fun setQuery(q: String) = _list.update { it.copy(query = q) }
    fun setTransport(t: TransportFilter) = _list.update { it.copy(transport = t) }
    fun setType(t: TypeFilter) = _list.update { it.copy(type = t) }

    fun toggleCountry(country: String) =
        _list.update { it.copy(expandedCountry = if (it.expandedCountry == country) null else country) }

    fun select(server: Server) = settings.update { it.copy(selectedId = server.id) }

    fun consumeMessage() = _list.update { it.copy(message = null) }

    fun finishOnboarding() = settings.update { it.copy(onboardingDone = true) }

    // ---- ping and Smart Fastest ------------------------------------------

    /** TCP-pings every server in batches of 4 and stores the result in the list and cache. */
    fun pingAll() {
        if (pingJob?.isActive == true) return
        _list.update { it.copy(pinging = true) }
        pingJob = viewModelScope.launch {
            val collected = LinkedHashMap<String, Int?>()
            try {
                for (batch in _list.value.all.chunked(PING_BATCH)) {
                    val results = batch.map { s -> async { s.id to repo.ping(s) } }.awaitAll()
                    val byId = results.toMap()
                    collected.putAll(byId)
                    _list.update { st ->
                        st.copy(
                            servers = st.servers.map { s -> if (s.id in byId) s.copy(pingMs = byId[s.id]) else s },
                            imported = st.imported.map { s -> if (s.id in byId) s.copy(pingMs = byId[s.id]) else s },
                        )
                    }
                }
                repo.savePings(collected)
            } finally {
                _list.update { it.copy(pinging = false) }
            }
        }
    }

    /**
     * Quick Connect. Uses Smart Server Selection (Fastest or Low Ping) over the servers that match
     * the Protocol settings. When nothing matching answers, the best server overall is used.
     */
    fun connectFastest() {
        if (quickConnectJob?.isActive == true) return
        quickConnectJob = viewModelScope.launch {
            _list.update { it.copy(message = str(R.string.msg_finding_server)) }
            val pick = oneVpn.picker.pickBest()
            _list.update { it.copy(message = null) }
            if (pick == null) {
                _list.update { it.copy(message = str(R.string.msg_no_server)) }
                return@launch
            }
            if (pick.fallbackUsed) _list.update { it.copy(message = str(R.string.msg_protocol_fallback)) }
            select(pick.server)
            controller.connect(pick.server)
        }
    }

    private fun str(id: Int): String = getApplication<Application>().getString(id)

    fun connect(server: Server) {
        select(server)
        controller.connect(server)
    }

    // ---- import -----------------------------------------------------------

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            try {
                val (name, text) = withContext(Dispatchers.IO) {
                    val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                        ?: "Imported profile"
                    val lower = displayName.lowercase()
                    require(lower.endsWith(".ovpn") || lower.endsWith(".conf")) { str(R.string.msg_import_bad_type) }
                    val content = resolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            require(total <= MAX_IMPORT_BYTES) { "The file is too large for a VPN profile." }
                            out.write(buf, 0, n)
                        }
                        out.toString(Charsets.UTF_8.name())
                    } ?: throw IllegalArgumentException(str(R.string.msg_import_open_failed))
                    displayName to content
                }
                val server = repo.importConfig(name, text)
                val updatedImported = withContext(Dispatchers.IO) { repo.loadImported() }
                _list.update {
                    it.copy(
                        imported = updatedImported,
                        message = getApplication<Application>().getString(R.string.msg_imported, server.name, server.vpnType.label),
                    )
                }
                select(server)
            } catch (e: IllegalArgumentException) {
                _list.update { it.copy(message = e.message ?: str(R.string.msg_import_failed)) }
            } catch (e: Exception) {
                _list.update { it.copy(message = getApplication<Application>().getString(R.string.msg_import_failed_reason, e.message ?: "?")) }
            }
        }
    }

    fun removeImported(server: Server) {
        viewModelScope.launch {
            repo.removeImported(server.id)
            val updatedImported = withContext(Dispatchers.IO) { repo.loadImported() }
            _list.update { it.copy(imported = updatedImported) }
        }
    }

    /** Drops the in-memory synced list after the cache files were deleted. */
    fun onCacheCleared() = _list.update { it.copy(servers = emptyList()) }

    fun runLeakTest() {
        leakJob?.cancel()
        _leakTest.update { it.copy(checking = true, error = null) }
        leakJob = viewModelScope.launch {
            _leakTest.value = oneVpn.leakChecker.run()
        }
    }

    private companion object {
        const val PING_BATCH = 4
        const val REFRESH_AFTER_MS = 60L * 60 * 1000
        const val MAX_IMPORT_BYTES = 512 * 1024
    }
}

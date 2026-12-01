package com.urraihanx.onevpn.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.urraihanx.onevpn.OneVpnApp
import com.urraihanx.onevpn.data.ProtocolFilter
import com.urraihanx.onevpn.data.Server
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ListState(
    val servers: List<Server> = emptyList(),
    val imported: List<Server> = emptyList(),
    val filter: ProtocolFilter = ProtocolFilter.ALL,
    val syncing: Boolean = false,
    val pinging: Boolean = false,
    val favorites: Set<String> = emptySet(),
    val selectedId: String? = null,
    val message: String? = null,
    val autoReconnect: Boolean = true,
    val dnsPreset: String = "off",
) {
    val all: List<Server> get() = imported + servers

    val selected: Server?
        get() = all.firstOrNull { it.id == selectedId } ?: all.firstOrNull()

    /** Servers shown for the active filter chip. */
    val visible: List<Server>
        get() = when (filter) {
            ProtocolFilter.ALL -> all.sortedWith(favoriteFirst())
            ProtocolFilter.OPENVPN -> all.filter { it.type == "OPENVPN" }.sortedWith(favoriteFirst())
            ProtocolFilter.WIREGUARD -> all.filter { it.type == "WIREGUARD" }.sortedWith(favoriteFirst())
            ProtocolFilter.FASTEST -> all.filter { it.pingMs != null }.sortedBy { it.pingMs }
        }

    private fun favoriteFirst() = compareByDescending<Server> { it.id in favorites }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val oneVpn = app as OneVpnApp
    private val repo = oneVpn.repository
    private val settings = oneVpn.settings
    val controller = oneVpn.controller

    private val _list = MutableStateFlow(
        ListState(
            servers = repo.loadCached(),
            imported = repo.loadImported(),
            favorites = settings.favorites,
            selectedId = settings.selectedId,
            autoReconnect = settings.autoReconnect,
            dnsPreset = settings.dnsPreset,
        ),
    )
    val list: StateFlow<ListState> = _list.asStateFlow()

    private var pingJob: Job? = null

    init {
        sync()
    }

    // ---- list -------------------------------------------------------------

    fun sync() {
        if (_list.value.syncing) return
        _list.update { it.copy(syncing = true) }
        viewModelScope.launch {
            val result = repo.sync()
            _list.update { it.copy(servers = result.servers, syncing = false, message = result.warning) }
            if (result.servers.isNotEmpty() && result.servers.none { it.pingMs != null }) pingAll()
        }
    }

    fun setFilter(filter: ProtocolFilter) {
        _list.update { it.copy(filter = filter) }
        if (filter == ProtocolFilter.FASTEST && _list.value.all.none { it.pingMs != null }) pingAll()
    }

    fun select(server: Server) {
        settings.selectedId = server.id
        _list.update { it.copy(selectedId = server.id) }
    }

    fun toggleFavorite(server: Server) {
        val next = _list.value.favorites.toMutableSet().apply {
            if (!add(server.id)) remove(server.id)
        }
        settings.favorites = next
        _list.update { it.copy(favorites = next) }
    }

    fun consumeMessage() = _list.update { it.copy(message = null) }

    // ---- ping and Smart Fastest ------------------------------------------

    /** TCP-pings every server in batches of 4 and stores the result in the list. */
    fun pingAll() {
        if (pingJob?.isActive == true) return
        _list.update { it.copy(pinging = true) }
        pingJob = viewModelScope.launch {
            try {
                val targets = _list.value.all
                for (batch in targets.chunked(PING_BATCH)) {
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

    /** Pings (if needed) and connects to the lowest-latency server in the current pool. */
    fun connectFastest() {
        viewModelScope.launch {
            if (_list.value.all.none { it.pingMs != null }) {
                _list.update { it.copy(message = "Finding the fastest server…") }
                pingAll()
                pingJob?.join()
                _list.update { it.copy(message = null) }
            }
            val st = _list.value
            val pool = when (st.filter) {
                ProtocolFilter.OPENVPN -> st.all.filter { it.type == "OPENVPN" }
                ProtocolFilter.WIREGUARD -> st.all.filter { it.type == "WIREGUARD" }
                else -> st.all
            }
            val best = pool.filter { it.pingMs != null }.minByOrNull { it.pingMs!! }
            if (best == null) {
                _list.update { it.copy(message = "No reachable server found. Check your connection.") }
                return@launch
            }
            select(best)
            controller.connect(best)
        }
    }

    fun connect(server: Server) {
        select(server)
        controller.connect(server)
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
                        selectedId = server.id,
                        message = "Imported ${server.name} (${server.vpnType.label}).",
                    )
                }
                settings.selectedId = server.id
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

    // ---- settings ---------------------------------------------------------

    fun setAutoReconnect(enabled: Boolean) {
        settings.autoReconnect = enabled
        _list.update { it.copy(autoReconnect = enabled) }
    }

    fun setDns(preset: String) {
        settings.dnsPreset = preset
        _list.update { it.copy(dnsPreset = preset) }
    }

    private companion object {
        const val PING_BATCH = 4
    }
}

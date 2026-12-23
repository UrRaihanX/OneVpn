package com.urraihanx.onevpn.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Picks the server for Quick Connect, the Quick Settings tile, app shortcut, and launch auto-connect.
 * Lives in the data layer so none of those need a ViewModel. Honors Protocol settings and
 * the Smart Server Selection mode.
 */
class ServerPicker(
    private val repo: ServerRepository,
    private val settings: Settings,
) {
    fun allServers(): List<Server> = repo.loadImported() + repo.loadCached()

    /** True when [s] fits the VPN protocol and transport the user chose. */
    fun matches(s: Server, p: Prefs = settings.current): Boolean {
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
        return typeOk && transportOk
    }

    /** The server last used, when it still exists and still fits the Protocol settings. */
    fun lastUsed(): Server? {
        val p = settings.current
        val id = p.selectedId ?: return null
        return allServers().firstOrNull { it.id == id && matches(it, p) }
    }

    data class Pick(val server: Server, val fallbackUsed: Boolean)

    /**
     * Probes candidates and returns the best one, or null when nothing answers.
     * [fallbackUsed] is true when nothing matched the Protocol settings and the best overall was taken.
     */
    suspend fun pickBest(
        excludeIds: Set<String> = emptySet(),
        preferredCountryCode: String? = null,
    ): Pick? = withContext(Dispatchers.IO) {
        val p = settings.current
        val all = allServers().filterNot { it.id in excludeIds }
        if (all.isEmpty()) return@withContext null

        val matching = all.filter { matches(it, p) }
        val basePool = matching.ifEmpty { all }
        val fallbackUsed = matching.isEmpty() && p.hasProtocolFilter()

        if (!preferredCountryCode.isNullOrBlank()) {
            val sameCountry = basePool.filter { it.countryCode.equals(preferredCountryCode, ignoreCase = true) }
            if (sameCountry.isNotEmpty()) {
                pickFromPool(sameCountry, p, fallbackUsed)?.let { return@withContext it }
                val others = basePool.filterNot { it.countryCode.equals(preferredCountryCode, ignoreCase = true) }
                if (others.isNotEmpty()) {
                    return@withContext pickFromPool(others, p, fallbackUsed)
                }
                return@withContext null
            }
        }
        pickFromPool(basePool, p, fallbackUsed)
    }

    private suspend fun pickFromPool(pool: List<Server>, p: Prefs, fallbackUsed: Boolean): Pick? {
        val shortlist = pool
            .sortedBy { it.pingMs ?: Int.MAX_VALUE }
            .take(SHORTLIST)

        val gate = Semaphore(PARALLEL)
        val first = coroutineScope {
            shortlist.map { s -> async { gate.withPermit { s to repo.ping(s) } } }.awaitAll()
        }.mapNotNull { (s, ms) -> ms?.let { s to it } }
        if (first.isEmpty()) {
            // Firewalled WireGuard/UDP servers may drop TCP & ICMP probes while still accepting UDP tunnel handshakes.
            val udpFallback = shortlist
                .filter { it.vpnType == VpnType.WIREGUARD || it.transport != "TCP" }
                .maxByOrNull { it.speedMbps ?: 0.0 }
                ?: return null
            AppLog.d(TAG, "Picked ${udpFallback.name} via UDP/WireGuard fallback (no TCP/ICMP probe response)")
            return Pick(udpFallback, fallbackUsed = fallbackUsed)
        }

        val ranked = first.sortedBy { it.second }
        val best: Server = when (p.serverSelection) {
            ServerSelection.LOW_PING -> ranked.first().let { (s, ms) -> s.copy(pingMs = ms) }
            ServerSelection.FASTEST -> {
                // Re-probe the front runners twice and rank by the median, so one lucky
                // packet does not beat a steadier server.
                val finalists = ranked.take(FINALISTS)
                val scored = coroutineScope {
                    finalists.map { (s, ms) ->
                        async {
                            val samples = mutableListOf(ms)
                            repeat(2) { gate.withPermit { repo.ping(s) }?.let(samples::add) }
                            samples.sort()
                            s to samples[samples.size / 2]
                        }
                    }.awaitAll()
                }
                scored.minBy { (s, median) -> median - ((s.speedMbps ?: 0.0).coerceIn(0.0, 200.0) * 0.4).toInt() }
                    .let { (s, ms) -> s.copy(pingMs = ms) }
            }
        }
        AppLog.d(TAG, "Picked ${best.name} (${best.pingMs} ms) mode=${p.serverSelection} pool=${pool.size}")
        return Pick(best, fallbackUsed = fallbackUsed)
    }

    private fun Prefs.hasProtocolFilter(): Boolean =
        vpnPreference != VpnPreference.AUTO || transportPreference != TransportPreference.AUTO

    private companion object {
        const val TAG = "ServerPicker"
        const val SHORTLIST = 30
        const val FINALISTS = 5
        const val PARALLEL = 8
    }
}

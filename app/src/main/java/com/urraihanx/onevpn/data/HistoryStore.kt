package com.urraihanx.onevpn.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class SessionRecord(
    val serverName: String,
    val country: String,
    val flag: String,
    val type: String,
    val startedAtMs: Long,
    val durationSec: Long,
    val bytesIn: Long,
    val bytesOut: Long,
)

/** Last [MAX] finished sessions, kept in SharedPreferences as JSON. */
class HistoryStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("onevpn_history", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SessionRecord.serializer())

    private val _sessions = MutableStateFlow(load())
    val sessions: StateFlow<List<SessionRecord>> = _sessions.asStateFlow()

    @Synchronized
    fun add(record: SessionRecord) {
        val next = (listOf(record) + _sessions.value).take(MAX)
        _sessions.value = next
        persist(next)
    }

    @Synchronized
    fun clear() {
        _sessions.value = emptyList()
        persist(emptyList())
    }

    private fun load(): List<SessionRecord> {
        val raw = sp.getString(KEY, null) ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
    }

    private fun persist(list: List<SessionRecord>) {
        sp.edit().putString(KEY, json.encodeToString(serializer, list)).apply()
    }

    private companion object {
        const val KEY = "sessions"
        const val MAX = 50
    }
}

package com.urraihanx.onevpn

import android.app.Application
import com.urraihanx.onevpn.data.HistoryStore
import com.urraihanx.onevpn.data.ServerRepository
import com.urraihanx.onevpn.data.Settings
import com.urraihanx.onevpn.vpn.VpnController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

/** Process-wide singletons. The VPN outlives any Activity, so state lives here. */
class OneVpnApp : Application() {
    lateinit var settings: Settings
        private set
    lateinit var history: HistoryStore
        private set
    lateinit var repository: ServerRepository
        private set
    lateinit var controller: VpnController
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        history = HistoryStore(this)
        repository = ServerRepository(this, OkHttpClient())
        controller = VpnController(this, repository, settings, history, appScope)
    }
}

package com.urraihanx.onevpn

import android.app.Application
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.HistoryStore
import com.urraihanx.onevpn.data.LeakChecker
import com.urraihanx.onevpn.data.ServerPicker
import com.urraihanx.onevpn.data.ServerRepository
import com.urraihanx.onevpn.data.Settings
import com.urraihanx.onevpn.system.Language
import com.urraihanx.onevpn.system.UpdateManager
import com.urraihanx.onevpn.vpn.NetworkWatcher
import com.urraihanx.onevpn.vpn.VpnController
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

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
    lateinit var picker: ServerPicker
        private set
    lateinit var updates: UpdateManager
        private set
    lateinit var leakChecker: LeakChecker
        private set
    lateinit var networkWatcher: NetworkWatcher
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        history = HistoryStore(this)
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
        repository = ServerRepository(this, http)
        picker = ServerPicker(repository, settings)
        controller = VpnController(this, repository, settings, history, appScope, picker)
        updates = UpdateManager(this, http, settings)
        leakChecker = LeakChecker(this, http)
        networkWatcher = NetworkWatcher(this, settings, controller)
        networkWatcher.start()

        // Keep process-wide switches in step with the saved settings.
        Language.apply(settings.current.language)
        AppLog.verbose = settings.current.verboseLogging
        appScope.launch {
            settings.prefs.collect { p ->
                AppLog.verbose = p.verboseLogging
                controller.applyLiveSpeedSetting()
            }
        }
    }
}

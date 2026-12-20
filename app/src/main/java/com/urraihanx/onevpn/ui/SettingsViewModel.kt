package com.urraihanx.onevpn.ui

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.urraihanx.onevpn.OneVpnApp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.AppLanguage
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.DNS_CUSTOM
import com.urraihanx.onevpn.data.PinLock
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.ProxyType
import com.urraihanx.onevpn.data.ServerSelection
import com.urraihanx.onevpn.data.SessionRecord
import com.urraihanx.onevpn.data.SplitMode
import com.urraihanx.onevpn.data.ThemeMode
import com.urraihanx.onevpn.data.TransportPreference
import com.urraihanx.onevpn.data.VpnPreference
import com.urraihanx.onevpn.system.AppLock
import com.urraihanx.onevpn.system.DeviceState
import com.urraihanx.onevpn.system.Language
import com.urraihanx.onevpn.system.UpdateResult
import com.urraihanx.onevpn.system.UpdateDownloadState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppInfo(
    val label: String,
    val packageName: String,
    val icon: ImageBitmap,
    val isSystem: Boolean,
)

/** What Android currently says about the switches Settings shows live status for. */
data class DeviceUi(
    val batteryUnrestricted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val locationGranted: Boolean = false,
    val backgroundLocationGranted: Boolean = false,
    val tile: DeviceState.TileStatus = DeviceState.TileStatus.UNKNOWN,
    val biometricAvailable: Boolean = false,
)

data class AppsState(val apps: List<AppInfo> = emptyList(), val loading: Boolean = false)

/**
 * Owns every Settings action: persists the value, applies it to the running app
 * (language, lock, kill switch, live speed) and flags tunnel settings that need a reconnect.
 */
class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val oneVpn = app as OneVpnApp
    private val settings = oneVpn.settings
    val controller = oneVpn.controller

    val prefs: StateFlow<Prefs> = settings.prefs
    val update: StateFlow<UpdateResult> = oneVpn.updates.result
    val updateDialogVisible: StateFlow<Boolean> = oneVpn.updates.dialogVisible
    val updateDownload: StateFlow<UpdateDownloadState> = oneVpn.updates.download

    /** Finished sessions, for the usage totals on the Data & Storage page. */
    val history: StateFlow<List<SessionRecord>> = oneVpn.history.sessions

    private val _pendingReconnect = MutableStateFlow(false)

    /** A connect-time setting changed while a tunnel is up. */
    val pendingReconnect: StateFlow<Boolean> = _pendingReconnect.asStateFlow()

    private val _apps = MutableStateFlow(AppsState())
    val apps: StateFlow<AppsState> = _apps.asStateFlow()

    private val _device = MutableStateFlow(DeviceUi())
    val device: StateFlow<DeviceUi> = _device.asStateFlow()

    private val _cacheBytes = MutableStateFlow(0L)
    val cacheBytes: StateFlow<Long> = _cacheBytes.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** One-shot snackbar texts. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var appsJob: Job? = null

    init {
        viewModelScope.launch {
            controller.state.collect { s ->
                // Once the tunnel is down there is nothing left to reconnect.
                if (s.isIdle) _pendingReconnect.value = false
            }
        }
        refreshDevice()
    }

    private fun say(@StringRes id: Int, vararg args: Any) {
        _messages.tryEmit(getApplication<Application>().getString(id, *args))
    }

    private fun tunnelSettingChanged() {
        if (!controller.state.value.isIdle) _pendingReconnect.value = true
    }

    private fun change(tunnel: Boolean = false, block: (Prefs) -> Prefs) {
        settings.update(block)
        if (tunnel) tunnelSettingChanged()
    }

    fun reconnectNow() {
        _pendingReconnect.value = false
        controller.reconnect()
    }

    // ---- device state -----------------------------------------------------

    /** Call when Settings comes back to the front: permissions may have changed in system screens. */
    fun refreshDevice() {
        val ctx = getApplication<Application>()
        _device.value = DeviceUi(
            batteryUnrestricted = DeviceState.isIgnoringBatteryOptimizations(ctx),
            notificationsGranted = DeviceState.notificationsGranted(ctx),
            locationGranted = DeviceState.locationGranted(ctx),
            backgroundLocationGranted = DeviceState.backgroundLocationGranted(ctx),
            tile = DeviceState.tileStatus(ctx),
            biometricAvailable = AppLock.biometricAvailable(ctx),
        )
    }

    fun requestAddTile(): Boolean {
        val started = DeviceState.requestAddTile(getApplication()) { refreshDevice() }
        return started
    }

    // ---- 1. connection and protocol --------------------------------------

    fun setVpnPreference(v: VpnPreference) = change { it.copy(vpnPreference = v) }
    fun setTransportPreference(t: TransportPreference) = change { it.copy(transportPreference = t) }
    fun setAutoConnectOnLaunch(on: Boolean) = change { it.copy(autoConnectOnLaunch = on) }
    fun setAutoConnectOnBoot(on: Boolean) = change { it.copy(autoConnectOnBoot = on) }
    fun setAutoConnectUntrustedWifi(on: Boolean) = change { it.copy(autoConnectUntrustedWifi = on) }
    fun setAutoReconnect(on: Boolean) = change { it.copy(autoReconnect = on) }
    fun setConnectTimeout(seconds: Int) = change { it.copy(connectTimeoutSec = seconds) }
    fun setServerSelection(s: ServerSelection) = change { it.copy(serverSelection = s) }

    fun addTrustedSsid(ssid: String) {
        val clean = ssid.trim()
        if (clean.isEmpty()) return
        change { it.copy(trustedSsids = it.trustedSsids + clean) }
    }

    fun removeTrustedSsid(ssid: String) = change { it.copy(trustedSsids = it.trustedSsids - ssid) }

    /** The Wi-Fi name the phone is on now, or null when Android hides it. */
    fun currentSsid(): String? = oneVpn.networkWatcher.readSsid()

    // ---- 2. security and privacy -----------------------------------------

    fun setKillSwitch(on: Boolean) {
        change(tunnel = true) { it.copy(killSwitch = on) }
        if (!on) controller.releaseKillSwitch()
    }

    fun setThreatProtection(on: Boolean) = change(tunnel = true) { it.copy(threatProtection = on) }
    fun setDnsLeakProtection(on: Boolean) = change(tunnel = true) { it.copy(dnsLeakProtection = on) }
    fun setBlockIpv6(on: Boolean) = change(tunnel = true) { it.copy(blockIpv6 = on) }

    /** Turns App Lock on with a new PIN. */
    fun enableAppLock(pin: String) {
        if (!PinLock.isValidPin(pin)) return
        viewModelScope.launch {
            val salt = PinLock.newSalt()
            val hash = withContext(Dispatchers.Default) { PinLock.hash(pin, salt) }
            change { it.copy(appLockEnabled = true, pinSalt = salt, pinHash = hash) }
            say(R.string.msg_lock_on)
        }
    }

    fun changePin(pin: String) {
        if (!PinLock.isValidPin(pin)) return
        viewModelScope.launch {
            val salt = PinLock.newSalt()
            val hash = withContext(Dispatchers.Default) { PinLock.hash(pin, salt) }
            change { it.copy(pinSalt = salt, pinHash = hash) }
            say(R.string.msg_pin_changed)
        }
    }

    /** The caller has already confirmed the PIN. */
    fun disableAppLock() {
        change { it.copy(appLockEnabled = false, appLockBiometric = false, pinSalt = "", pinHash = "") }
        AppLock.onSettingChanged(false)
        say(R.string.msg_lock_off)
    }

    fun setBiometric(on: Boolean) = change { it.copy(appLockBiometric = on) }

    // ---- 3. network and routing ------------------------------------------

    fun setDnsMode(mode: String) = change(tunnel = true) { it.copy(dnsMode = mode) }

    /** Saves and activates custom resolvers. The caller has already validated them. */
    fun applyCustomDns(primary: String, secondary: String) {
        change(tunnel = true) { it.copy(dnsMode = DNS_CUSTOM, customDns1 = primary.trim(), customDns2 = secondary.trim()) }
        say(R.string.msg_dns_saved)
    }

    fun setSplitMode(mode: SplitMode) = change(tunnel = true) { it.copy(splitMode = mode) }

    fun toggleSplitApp(packageName: String) = change(tunnel = true) {
        val next = it.splitApps.toMutableSet()
        if (!next.add(packageName)) next.remove(packageName)
        it.copy(splitApps = next)
    }

    fun clearSplitApps() = change(tunnel = true) { it.copy(splitApps = emptySet()) }

    fun setAllowLan(on: Boolean) = change(tunnel = true) { it.copy(allowLan = on) }

    /** [mtu] is 0 for automatic or a value already checked against the safe range. */
    fun setMtu(mtu: Int) = change(tunnel = true) { it.copy(mtu = mtu) }

    fun saveProxy(type: ProxyType, host: String, port: Int, user: String, pass: String) {
        change(tunnel = true) {
            if (type == ProxyType.NONE) {
                it.copy(proxyType = ProxyType.NONE)
            } else {
                it.copy(
                    proxyType = type,
                    proxyHost = host.trim(),
                    proxyPort = port,
                    // OpenVPN's SOCKS support has no credentials, so they are only kept for HTTP.
                    proxyUser = if (type == ProxyType.HTTP) user.trim() else "",
                    proxyPass = if (type == ProxyType.HTTP) pass else "",
                )
            }
        }
        say(if (type == ProxyType.NONE) R.string.msg_proxy_saved else R.string.msg_proxy_saved_tcp)
    }

    /** Lists launchable apps (without this one) for the split tunneling picker. */
    fun loadApps() {
        if (_apps.value.apps.isNotEmpty() || appsJob?.isActive == true) return
        _apps.update { it.copy(loading = true) }
        appsJob = viewModelScope.launch {
            val list = withContext(Dispatchers.Default) {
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
                                isSystem = info.flags and ApplicationInfo.FLAG_SYSTEM != 0 &&
                                    info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0,
                            )
                        }.getOrNull()
                    }
                    .sortedBy { it.label.lowercase() }
                    .toList()
            }
            _apps.value = AppsState(list, loading = false)
        }
    }

    // ---- 4. notifications and data ----------------------------------------

    fun setLiveSpeed(on: Boolean) {
        change { it.copy(liveSpeedNotification = on) }
        controller.applyLiveSpeedSetting()
    }

    fun setStatusAlerts(on: Boolean) = change { it.copy(statusAlerts = on) }
    fun setAutoRefreshServers(on: Boolean) = change { it.copy(autoRefreshServers = on) }

    fun clearHistory() {
        oneVpn.history.clear()
        say(R.string.msg_history_cleared)
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) { _cacheBytes.value = oneVpn.repository.cacheSizeBytes() }
    }

    /** Deletes the synced server list and downloaded profiles, then reports how much was freed. */
    fun clearCache(onCleared: () -> Unit) {
        viewModelScope.launch {
            val freed = oneVpn.repository.clearCache()
            _cacheBytes.value = oneVpn.repository.cacheSizeBytes()
            onCleared()
            say(R.string.msg_cache_cleared, formatBytes(freed))
        }
    }

    // ---- 5. app experience -------------------------------------------------

    fun setTheme(mode: ThemeMode) = change { it.copy(theme = mode) }
    fun setAccent(key: String) = change { it.copy(accent = key) }
    fun setAnimations(on: Boolean) = change { it.copy(animations = on) }
    fun setHaptics(on: Boolean) = change { it.copy(haptics = on) }
    fun setSound(on: Boolean) = change { it.copy(sound = on) }
    fun setAutoUpdateCheck(on: Boolean) = change { it.copy(autoUpdateCheck = on) }

    fun setLanguage(language: AppLanguage) {
        change { it.copy(language = language) }
        // Recreates the Activity so every string reloads.
        Language.apply(language)
    }

    fun checkForUpdates() {
        viewModelScope.launch { oneVpn.updates.check() }
    }

    fun dismissUpdate() = oneVpn.updates.dismiss()

    fun downloadUpdate(update: UpdateResult.Available) {
        viewModelScope.launch { oneVpn.updates.download(update) }
    }

    fun installDownloaded(): Boolean = oneVpn.updates.installDownloaded()
    fun canInstallPackages(): Boolean = oneVpn.updates.canInstallPackages()
    fun openInstallPermissionSettings() = oneVpn.updates.openInstallPermissionSettings()
    fun resetUpdateDownload() = oneVpn.updates.resetDownload()

    // ---- 6. about and troubleshooting --------------------------------------

    fun setVerboseLogging(on: Boolean) {
        change { it.copy(verboseLogging = on) }
        AppLog.verbose = on
        AppLog.i("Settings", "Verbose logging ${if (on) "on" else "off"}")
    }

    fun clearLogs() = AppLog.clear()

    /** Every setting back to its default. Keeps the selected server, favorites and sync time. */
    fun resetAll() {
        settings.resetToDefaults()
        controller.releaseKillSwitch()
        AppLog.verbose = false
        AppLock.onSettingChanged(false)
        Language.apply(AppLanguage.SYSTEM)
        tunnelSettingChanged()
        refreshDevice()
        say(R.string.msg_reset_done)
    }

    fun toast(@StringRes id: Int, vararg args: Any) = say(id, *args)

    companion object {
        fun formatBytes(bytes: Long): String = when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
            else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        }
    }
}

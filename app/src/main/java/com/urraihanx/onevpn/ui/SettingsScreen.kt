package com.urraihanx.onevpn.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.urraihanx.onevpn.BuildConfig
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.ServerSelection
import com.urraihanx.onevpn.data.TransportPreference
import com.urraihanx.onevpn.data.VpnPreference
import com.urraihanx.onevpn.data.CONNECT_TIMEOUT_CHOICES
import com.urraihanx.onevpn.system.AppLock
import com.urraihanx.onevpn.system.DeviceState
import kotlin.math.roundToInt

/** Every Settings screen. [depth] 0 is the hub, 2 is a page opened from a category page. */
enum class SettingsPage(val depth: Int) {
    HUB(0),
    CONNECTION(1),
    TRUSTED_WIFI(2),
    SECURITY(1),
    DNS(2),
    NETWORK(1),
    SPLIT(2),
    PROXY(2),
    APP(1),
    DATA(1),
    ABOUT(1),
    LOGS(2);

    /** Where Back goes from this page. */
    fun back(): SettingsPage = when (this) {
        TRUSTED_WIFI -> CONNECTION
        DNS -> SECURITY
        SPLIT, PROXY -> NETWORK
        LOGS -> ABOUT
        else -> HUB
    }
}

/** Starts a system screen and tells App Lock that coming back is not a reason to relock. */
fun Context.openExternal(intent: Intent): Boolean {
    AppLock.expectReturn()
    return try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}

fun Context.asFragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

@Composable
fun SettingsScreen(
    page: SettingsPage,
    onPage: (SettingsPage) -> Unit,
    prefs: Prefs,
    vm: SettingsViewModel,
    onImport: () -> Unit,
    onCacheCleared: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshDevice() }
    val motion = LocalAnimations.current
    val glow = Ov.accent
    Column(
        modifier
            .fillMaxSize()
            // A faint accent glow at the top of every Settings page.
            .drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        listOf(glow.copy(alpha = 0.10f), Color.Transparent),
                        endY = size.height * 0.35f,
                    ),
                )
            },
    ) {
        AnimatedContent(
            targetState = page,
            transitionSpec = { pageTransition(initialState, targetState, motion) },
            label = "settingsPage",
            modifier = Modifier.fillMaxSize(),
        ) { target ->
            val back = { onPage(target.back()) }
            Column(Modifier.fillMaxSize()) {
                when (target) {
                    SettingsPage.HUB -> Hub(prefs, onPage, vm)
                    SettingsPage.CONNECTION -> ConnectionPage(prefs, vm, onPage, back)
                    SettingsPage.TRUSTED_WIFI -> TrustedWifiPage(prefs, vm, back)
                    SettingsPage.SECURITY -> SecurityPage(prefs, vm, onPage, back)
                    SettingsPage.NETWORK -> NetworkPage(prefs, vm, onPage, back)
                    SettingsPage.DNS -> DnsPage(prefs, vm, back)
                    SettingsPage.SPLIT -> SplitPage(prefs, vm, back)
                    SettingsPage.PROXY -> ProxyPage(prefs, vm, back)
                    SettingsPage.APP -> AppPage(prefs, vm, back)
                    SettingsPage.DATA -> DataPage(prefs, vm, onImport, onCacheCleared, back)
                    SettingsPage.ABOUT -> AboutPage(prefs, vm, onPage, back)
                    SettingsPage.LOGS -> LogsPage(back)
                }
            }
        }
    }
}

/** Going deeper slides in from the right, going back slides in from the left. Plain cut when motion is off. */
private fun pageTransition(from: SettingsPage, to: SettingsPage, motion: Boolean): ContentTransform {
    if (!motion) return EnterTransition.None togetherWith ExitTransition.None
    val deeper = to.depth > from.depth || (to.depth == from.depth && to.ordinal > from.ordinal)
    val enter = tween<Float>(Motion.base, easing = Motion.enter)
    val exit = tween<Float>(Motion.fast, easing = Motion.exit)
    val enterOffset = tween<IntOffset>(Motion.base, easing = Motion.enter)
    val exitOffset = tween<IntOffset>(Motion.base, easing = Motion.exit)
    return if (deeper) {
        (slideInHorizontally(enterOffset) { (it * 0.22f).roundToInt() } + fadeIn(enter)) togetherWith
            (slideOutHorizontally(exitOffset) { -(it * 0.12f).roundToInt() } + fadeOut(exit))
    } else {
        (slideInHorizontally(enterOffset) { -(it * 0.22f).roundToInt() } + fadeIn(enter)) togetherWith
            (slideOutHorizontally(exitOffset) { (it * 0.12f).roundToInt() } + fadeOut(exit))
    }
}

// ---- hub ------------------------------------------------------------------

@Composable
private fun Hub(prefs: Prefs, onPage: (SettingsPage) -> Unit, vm: SettingsViewModel) {
    val pending by vm.pendingReconnect.collectAsState()
    val cacheBytes by vm.cacheBytes.collectAsState()
    LaunchedEffect(Unit) { vm.refreshCacheSize() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.tab_settings), onBack = null)
        ReconnectBanner(pending, vm::reconnectNow)
        Spacer(Modifier.height(Space.xs))

        CategoryCard(Icons.Filled.Tune, stringResource(R.string.sec_connection), connectionSummary(prefs)) { onPage(SettingsPage.CONNECTION) }
        CategoryCard(Icons.Filled.Security, stringResource(R.string.sec_security), securitySummary(prefs)) { onPage(SettingsPage.SECURITY) }
        CategoryCard(Icons.Filled.Router, stringResource(R.string.sec_network), networkSummary(prefs)) { onPage(SettingsPage.NETWORK) }
        CategoryCard(Icons.Filled.Palette, stringResource(R.string.sec_app), appSummary(prefs)) { onPage(SettingsPage.APP) }
        CategoryCard(Icons.Filled.Storage, stringResource(R.string.sec_data), dataSummary(prefs, cacheBytes)) { onPage(SettingsPage.DATA) }
        CategoryCard(Icons.Filled.Info, stringResource(R.string.sec_about), stringResource(R.string.sec_about_summary, BuildConfig.VERSION_NAME)) {
            onPage(SettingsPage.ABOUT)
        }
        Spacer(Modifier.height(Space.xxl))
    }
}

@Composable
fun protocolLabel(p: Prefs): String = when {
    p.vpnPreference == VpnPreference.AUTO && p.transportPreference == TransportPreference.AUTO -> stringResource(R.string.proto_auto)
    p.vpnPreference == VpnPreference.WIREGUARD -> stringResource(R.string.proto_wireguard)
    p.vpnPreference == VpnPreference.OPENVPN && p.transportPreference == TransportPreference.UDP -> stringResource(R.string.proto_ovpn_udp)
    p.vpnPreference == VpnPreference.OPENVPN && p.transportPreference == TransportPreference.TCP -> stringResource(R.string.proto_ovpn_tcp)
    p.vpnPreference == VpnPreference.OPENVPN -> stringResource(R.string.proto_ovpn_any)
    // Automatic protocol with a fixed transport.
    else -> stringResource(R.string.proto_auto_transport, p.transportPreference.label)
}

@Composable
private fun connectionSummary(p: Prefs): String {
    val auto = listOf(p.autoConnectOnLaunch, p.autoConnectOnBoot, p.autoConnectUntrustedWifi).count { it }
    return stringResource(R.string.sec_connection_summary, protocolLabel(p), auto)
}

@Composable
private fun securitySummary(p: Prefs): String {
    val on = listOf(p.killSwitch, p.threatProtection, p.dnsLeakProtection, p.blockIpv6, p.appLockEnabled).count { it }
    return LocalContext.current.resources.getQuantityString(R.plurals.sec_security_summary, on, on)
}

@Composable
private fun networkSummary(p: Prefs): String {
    val parts = buildList {
        add(if (p.splitActive()) stringResource(R.string.split_summary_on, p.splitApps.size) else stringResource(R.string.split_summary_off))
        add(if (p.mtu == 0) stringResource(R.string.mtu_auto) else "MTU ${p.mtu}")
    }
    return parts.joinToString(" · ")
}

@Composable
private fun dataSummary(p: Prefs, cacheBytes: Long): String =
    stringResource(R.string.sec_data_summary, SettingsViewModel.formatBytes(cacheBytes), onOff(p.autoRefreshServers))

@Composable
private fun appSummary(p: Prefs): String =
    stringResource(R.string.sec_app_summary, themeLabel(p.theme), languageLabel(p.language))

@Composable
fun onOff(on: Boolean): String = stringResource(if (on) R.string.on else R.string.off)

// ---- 1. connection and protocol -------------------------------------------

@Composable
private fun ConnectionPage(prefs: Prefs, vm: SettingsViewModel, onPage: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val device by vm.device.collectAsState()
    val pending by vm.pendingReconnect.collectAsState()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.sec_connection), onBack)
        ReconnectBanner(pending, vm::reconnectNow)

        SectionLabel(stringResource(R.string.group_protocol))
        Panel {
            ValueRow(stringResource(R.string.vpn_protocol), protocolLabel(prefs)) { dialog = "protocol" }
        }
        Hint(stringResource(R.string.vpn_protocol_hint))

        SectionLabel(stringResource(R.string.group_auto_connect))
        Panel {
            SwitchRow(
                stringResource(R.string.ac_launch),
                stringResource(R.string.ac_launch_desc),
                prefs.autoConnectOnLaunch,
                onChange = vm::setAutoConnectOnLaunch,
            )
            RowDivider()
            SwitchRow(
                stringResource(R.string.ac_boot),
                stringResource(R.string.ac_boot_desc),
                prefs.autoConnectOnBoot,
                onChange = vm::setAutoConnectOnBoot,
            )
            RowDivider()
            SwitchRow(
                stringResource(R.string.ac_wifi),
                stringResource(R.string.ac_wifi_desc),
                prefs.autoConnectUntrustedWifi,
                onChange = vm::setAutoConnectUntrustedWifi,
            )
            Reveal(prefs.autoConnectUntrustedWifi) {
                Column {
                    RowDivider()
                    NavRow(
                        Icons.Filled.Router,
                        stringResource(R.string.trusted_networks),
                        if (prefs.trustedSsids.isEmpty()) stringResource(R.string.trusted_none)
                        else stringResource(R.string.trusted_count, prefs.trustedSsids.size),
                    ) { onPage(SettingsPage.TRUSTED_WIFI) }
                }
            }
        }
        Reveal(prefs.autoConnectUntrustedWifi && !device.locationGranted) {
            Hint(stringResource(R.string.wifi_needs_location))
        }
        Reveal(prefs.autoConnectOnBoot || prefs.autoConnectUntrustedWifi) {
            Hint(stringResource(R.string.ac_permission_hint))
        }

        SectionLabel(stringResource(R.string.group_reliability))
        Panel {
            SwitchRow(
                stringResource(R.string.auto_reconnect),
                stringResource(R.string.auto_reconnect_desc),
                prefs.autoReconnect,
                onChange = vm::setAutoReconnect,
            )
            RowDivider()
            ActionRow(
                stringResource(R.string.battery_title),
                stringResource(if (device.batteryUnrestricted) R.string.battery_unrestricted else R.string.battery_optimized),
                stringResource(if (device.batteryUnrestricted) R.string.manage else R.string.battery_allow),
                statusColor = if (device.batteryUnrestricted) Ov.emerald else Ov.amber,
            ) {
                val intent = if (device.batteryUnrestricted) DeviceState.batteryListIntent() else DeviceState.batteryRequestIntent(ctx)
                if (!ctx.openExternal(intent) && !ctx.openExternal(DeviceState.batteryListIntent())) {
                    vm.toast(R.string.msg_cannot_open_settings)
                }
            }
        }
        Hint(stringResource(R.string.battery_hint))

        CollapsibleSection(stringResource(R.string.advanced_settings)) {
            ValueRow(stringResource(R.string.connect_timeout), stringResource(R.string.seconds, prefs.connectTimeoutSec)) {
                dialog = "timeout"
            }
            RowDivider()
            ValueRow(stringResource(R.string.smart_selection), selectionLabel(prefs.serverSelection)) { dialog = "selection" }
        }
        Hint(stringResource(R.string.smart_selection_hint))
        Spacer(Modifier.height(Space.xxl))
    }

    when (dialog) {
        "protocol" -> ChoiceDialog(
            title = stringResource(R.string.vpn_protocol),
            options = listOf(
                Triple(VpnPreference.AUTO to TransportPreference.AUTO, stringResource(R.string.proto_auto), stringResource(R.string.proto_auto_desc)),
                Triple(VpnPreference.WIREGUARD to TransportPreference.AUTO, stringResource(R.string.proto_wireguard), stringResource(R.string.proto_wireguard_desc)),
                Triple(VpnPreference.OPENVPN to TransportPreference.UDP, stringResource(R.string.proto_ovpn_udp), stringResource(R.string.proto_ovpn_udp_desc)),
                Triple(VpnPreference.OPENVPN to TransportPreference.TCP, stringResource(R.string.proto_ovpn_tcp), stringResource(R.string.proto_ovpn_tcp_desc)),
                Triple(VpnPreference.OPENVPN to TransportPreference.AUTO, stringResource(R.string.proto_ovpn_any), stringResource(R.string.proto_ovpn_any_desc)),
            ),
            selected = prefs.vpnPreference to prefs.transportPreference,
            onSelect = { (v, t) -> vm.setVpnPreference(v); vm.setTransportPreference(t) },
            onDismiss = { dialog = null },
        )
        "timeout" -> ChoiceDialog(
            title = stringResource(R.string.connect_timeout),
            options = CONNECT_TIMEOUT_CHOICES.map { Triple(it, stringResource(R.string.seconds, it), null) },
            selected = prefs.connectTimeoutSec,
            onSelect = vm::setConnectTimeout,
            onDismiss = { dialog = null },
        )
        "selection" -> ChoiceDialog(
            title = stringResource(R.string.smart_selection),
            options = ServerSelection.entries.map { Triple(it, selectionLabel(it), selectionDesc(it)) },
            selected = prefs.serverSelection,
            onSelect = vm::setServerSelection,
            onDismiss = { dialog = null },
        )
    }
}

@Composable
private fun selectionLabel(s: ServerSelection) =
    stringResource(if (s == ServerSelection.FASTEST) R.string.sel_fastest else R.string.sel_low_ping)

@Composable
private fun selectionDesc(s: ServerSelection) =
    stringResource(if (s == ServerSelection.FASTEST) R.string.sel_fastest_desc else R.string.sel_low_ping_desc)

// ---- trusted Wi-Fi --------------------------------------------------------

@Composable
private fun TrustedWifiPage(prefs: Prefs, vm: SettingsViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val device by vm.device.collectAsState()
    var adding by rememberSaveable { mutableStateOf(false) }

    val fine = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshDevice() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.trusted_networks), onBack)
        Hint(stringResource(R.string.trusted_hint))

        SectionLabel(stringResource(R.string.group_permissions))
        Panel {
            ActionRow(
                stringResource(R.string.perm_location),
                stringResource(if (device.locationGranted) R.string.perm_granted else R.string.perm_needed_ssid),
                stringResource(R.string.perm_allow),
                statusColor = if (device.locationGranted) Ov.emerald else Ov.amber,
                enabled = !device.locationGranted,
            ) {
                AppLock.expectReturn()
                fine.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= 29) {
                RowDivider()
                ActionRow(
                    stringResource(R.string.perm_background_location),
                    stringResource(if (device.backgroundLocationGranted) R.string.perm_granted else R.string.perm_background_needed),
                    stringResource(R.string.perm_open_settings),
                    statusColor = if (device.backgroundLocationGranted) Ov.emerald else Ov.amber,
                    enabled = device.locationGranted && !device.backgroundLocationGranted,
                ) { ctx.openExternal(DeviceState.appDetailsIntent(ctx)) }
            }
        }

        SectionLabel(stringResource(R.string.trusted_networks))
        Panel {
            if (prefs.trustedSsids.isEmpty()) {
                Hint(stringResource(R.string.trusted_empty))
            }
            prefs.trustedSsids.sorted().forEachIndexed { i, ssid ->
                if (i > 0) RowDivider()
                Row(
                    Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(ssid, color = Ov.text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.removeTrustedSsid(ssid) }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove), tint = Ov.dim)
                    }
                }
            }
        }

        Panel(Modifier.padding(top = Space.md)) {
            Column(Modifier.padding(Space.lg)) {
                Button(
                    onClick = {
                        val ssid = vm.currentSsid()
                        if (ssid == null) vm.toast(R.string.msg_ssid_unavailable) else vm.addTrustedSsid(ssid)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.trusted_add_current), style = MaterialTheme.typography.labelLarge) }
                Spacer(Modifier.height(Space.sm))
                androidx.compose.material3.OutlinedButton(
                    onClick = { adding = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.trusted_add_name), color = Ov.text, style = MaterialTheme.typography.labelLarge) }
            }
        }
        Spacer(Modifier.height(Space.xxl))
    }

    if (adding) {
        TextInputDialog(
            title = stringResource(R.string.trusted_add_name),
            label = stringResource(R.string.trusted_name_label),
            onSave = vm::addTrustedSsid,
            onDismiss = { adding = false },
        )
    }
}

// ---- 2. security and privacy ----------------------------------------------

@Composable
private fun SecurityPage(prefs: Prefs, vm: SettingsViewModel, onPage: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val device by vm.device.collectAsState()
    val pending by vm.pendingReconnect.collectAsState()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.sec_security), onBack)
        ReconnectBanner(pending, vm::reconnectNow)

        SectionLabel(stringResource(R.string.group_kill_switch))
        Panel {
            ActionRow(
                stringResource(R.string.always_on_title),
                stringResource(R.string.always_on_desc),
                stringResource(R.string.open),
            ) {
                if (!ctx.openExternal(DeviceState.vpnSettingsIntent())) vm.toast(R.string.msg_cannot_open_settings)
            }
            RowDivider()
            SwitchRow(
                stringResource(R.string.kill_switch),
                stringResource(R.string.kill_switch_desc),
                prefs.killSwitch,
                onChange = vm::setKillSwitch,
            )
        }
        Hint(stringResource(R.string.kill_switch_hint))

        SectionLabel(stringResource(R.string.group_threat))
        Panel {
            SwitchRow(
                stringResource(R.string.threat_protection),
                stringResource(R.string.threat_protection_desc),
                prefs.threatProtection,
                onChange = vm::setThreatProtection,
            )
        }
        Reveal(prefs.threatProtectionOverridden()) { Hint(stringResource(R.string.threat_overridden)) }

        SectionLabel(stringResource(R.string.group_leak))
        Panel {
            NavRow(Icons.Filled.Dns, stringResource(R.string.dns_title), dnsSummary(prefs)) { onPage(SettingsPage.DNS) }
            RowDivider()
            SwitchRow(
                stringResource(R.string.dns_leak),
                stringResource(R.string.dns_leak_desc),
                prefs.dnsLeakProtection,
                onChange = vm::setDnsLeakProtection,
            )
            RowDivider()
            SwitchRow(
                stringResource(R.string.block_ipv6),
                stringResource(R.string.block_ipv6_desc),
                prefs.blockIpv6,
                onChange = vm::setBlockIpv6,
            )
        }
        Hint(stringResource(R.string.leak_hint))

        SectionLabel(stringResource(R.string.group_app_lock))
        Panel {
            SwitchRow(
                stringResource(R.string.app_lock),
                stringResource(if (prefs.appLockEnabled) R.string.app_lock_on_desc else R.string.app_lock_desc),
                prefs.appLockEnabled,
            ) { on -> dialog = if (on) "pin_setup" else "pin_disable" }
            Reveal(prefs.appLockEnabled) { Column {
                RowDivider()
                SwitchRow(
                    stringResource(R.string.app_lock_biometric),
                    stringResource(if (device.biometricAvailable) R.string.app_lock_biometric_desc else R.string.app_lock_biometric_none),
                    prefs.appLockBiometric && device.biometricAvailable,
                    enabled = device.biometricAvailable,
                ) { on ->
                    if (!on) {
                        vm.setBiometric(false)
                    } else {
                        // Confirm the finger works before relying on it to unlock.
                        val activity = ctx.asFragmentActivity()
                        if (activity == null) vm.toast(R.string.msg_biometric_unavailable)
                        else AppLock.promptBiometric(activity) { vm.setBiometric(true) }
                    }
                }
                RowDivider()
                ValueRow(stringResource(R.string.change_pin), stringResource(R.string.change_pin_desc)) { dialog = "pin_verify_change" }
            } }
        }
        Spacer(Modifier.height(Space.xxl))
    }

    when (dialog) {
        "pin_setup" -> PinSetupDialog(
            title = stringResource(R.string.pin_setup_title),
            onSave = vm::enableAppLock,
            onDismiss = { dialog = null },
        )
        "pin_disable" -> PinPromptDialog(
            title = stringResource(R.string.pin_disable_title),
            message = stringResource(R.string.pin_disable_body),
            verify = { AppLock.checkPin(it, prefs) },
            onSuccess = vm::disableAppLock,
            onDismiss = { dialog = null },
        )
        "pin_verify_change" -> PinPromptDialog(
            title = stringResource(R.string.change_pin),
            message = stringResource(R.string.pin_current_body),
            verify = { AppLock.checkPin(it, prefs) },
            onSuccess = { dialog = "pin_change" },
            onDismiss = { if (dialog == "pin_verify_change") dialog = null },
        )
        "pin_change" -> PinSetupDialog(
            title = stringResource(R.string.change_pin),
            onSave = vm::changePin,
            onDismiss = { dialog = null },
        )
    }
}

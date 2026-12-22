package com.urraihanx.onevpn.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.AppLanguage
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.TransportPreference
import com.urraihanx.onevpn.data.VpnPreference
import com.urraihanx.onevpn.system.DeviceState
import kotlin.math.roundToInt

/** Settings screens. [HUB] is the main compact list; all other screens sit one level deep. */
enum class SettingsPage(val depth: Int) {
    HUB(0),
    DNS(1),
    SPLIT(1),
    PROXY(1),
    APPEARANCE(1),
    LOGS(1),
    UPDATES(1);

    fun back(): SettingsPage = HUB
}

/** Starts a system screen safely without crashing if no handler exists. */
fun Context.openExternal(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (e: ActivityNotFoundException) {
    false
} catch (e: SecurityException) {
    false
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
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshDevice()
        vm.refreshCacheSize()
    }
    val motion = LocalAnimations.current
    val glow = Ov.accent
    Column(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        listOf(glow.copy(alpha = 0.08f), Color.Transparent),
                        endY = size.height * 0.30f,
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
                    SettingsPage.HUB -> Hub(prefs, onPage, vm, onImport, onCacheCleared)
                    SettingsPage.DNS -> DnsPage(prefs, vm, back)
                    SettingsPage.SPLIT -> SplitPage(prefs, vm, back)
                    SettingsPage.PROXY -> ProxyPage(prefs, vm, back)
                    SettingsPage.APPEARANCE -> AppearancePage(prefs, vm, back)
                    SettingsPage.LOGS -> LogsPage(prefs, vm, back)
                    SettingsPage.UPDATES -> UpdatesPage(prefs, vm, back)
                }
            }
        }
    }
}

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

private enum class ProtocolOption(val vpn: VpnPreference, val transport: TransportPreference) {
    AUTOMATIC(VpnPreference.AUTO, TransportPreference.AUTO),
    WIREGUARD(VpnPreference.WIREGUARD, TransportPreference.AUTO),
    OPENVPN_UDP(VpnPreference.OPENVPN, TransportPreference.UDP),
    OPENVPN_TCP(VpnPreference.OPENVPN, TransportPreference.TCP),
    OPENVPN_ANY(VpnPreference.OPENVPN, TransportPreference.AUTO),
}

private fun currentProtocolOption(p: Prefs): ProtocolOption = when {
    p.vpnPreference == VpnPreference.WIREGUARD -> ProtocolOption.WIREGUARD
    p.vpnPreference == VpnPreference.OPENVPN && p.transportPreference == TransportPreference.UDP -> ProtocolOption.OPENVPN_UDP
    p.vpnPreference == VpnPreference.OPENVPN && p.transportPreference == TransportPreference.TCP -> ProtocolOption.OPENVPN_TCP
    p.vpnPreference == VpnPreference.OPENVPN -> ProtocolOption.OPENVPN_ANY
    else -> ProtocolOption.AUTOMATIC
}

@Composable
fun protocolLabel(p: Prefs): String = when {
    p.vpnPreference == VpnPreference.AUTO && p.transportPreference == TransportPreference.AUTO -> stringResource(R.string.set_proto_automatic)
    p.vpnPreference == VpnPreference.WIREGUARD -> stringResource(R.string.proto_wireguard)
    p.vpnPreference == VpnPreference.OPENVPN && p.transportPreference == TransportPreference.UDP -> stringResource(R.string.proto_ovpn_udp)
    p.vpnPreference == VpnPreference.OPENVPN && p.transportPreference == TransportPreference.TCP -> stringResource(R.string.proto_ovpn_tcp)
    p.vpnPreference == VpnPreference.OPENVPN -> stringResource(R.string.proto_ovpn_any)
    else -> stringResource(R.string.proto_auto_transport, p.transportPreference.label)
}

@Composable
fun onOff(on: Boolean): String = stringResource(if (on) R.string.on else R.string.off)

// ---- minimal single-page hub ----------------------------------------------

@Composable
private fun Hub(
    prefs: Prefs,
    onPage: (SettingsPage) -> Unit,
    vm: SettingsViewModel,
    onImport: () -> Unit,
    onCacheCleared: () -> Unit,
) {
    val ctx = LocalContext.current
    val pending by vm.pendingReconnect.collectAsStateWithLifecycle()
    val device by vm.device.collectAsStateWithLifecycle()
    val cacheBytes by vm.cacheBytes.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.tab_settings), onBack = null)
        ReconnectBanner(pending, vm::reconnectNow)

        // Connection
        CompactSectionHeader(stringResource(R.string.sec_connection), topPadding = Space.md)
        Panel {
            CompactNavRow(
                icon = Icons.Filled.Tune,
                title = stringResource(R.string.set_vpn_protocol),
                value = protocolLabel(prefs),
                onClick = { dialog = "protocol" },
            )
            RowDivider()
            CompactSwitchRow(
                icon = Icons.Filled.RocketLaunch,
                title = stringResource(R.string.set_auto_connect),
                checked = prefs.autoConnectOnLaunch,
                onChange = vm::setAutoConnectOnLaunch,
            )
            RowDivider()
            CompactSwitchRow(
                icon = Icons.Filled.Autorenew,
                title = stringResource(R.string.auto_reconnect),
                checked = prefs.autoReconnect,
                onChange = vm::setAutoReconnect,
            )
        }

        // Security
        CompactSectionHeader(stringResource(R.string.set_security))
        Panel {
            CompactSwitchRow(
                icon = Icons.Filled.Lock,
                title = stringResource(R.string.set_kill_switch),
                checked = prefs.killSwitch,
                onChange = vm::setKillSwitch,
            )
            RowDivider()
            CompactNavRow(
                icon = Icons.Filled.VerifiedUser,
                title = stringResource(R.string.set_always_on_vpn),
                value = stringResource(R.string.set_always_on_vpn_value),
                onClick = {
                    if (!ctx.openExternal(DeviceState.vpnSettingsIntent())) {
                        vm.toast(R.string.msg_cannot_open_settings)
                    }
                },
            )
        }

        // DNS
        CompactSectionHeader(stringResource(R.string.set_dns))
        Panel {
            CompactNavRow(
                icon = Icons.Filled.Dns,
                title = stringResource(R.string.dns_title),
                onClick = { onPage(SettingsPage.DNS) },
            )
        }

        // Network
        CompactSectionHeader(stringResource(R.string.sec_network))
        Panel {
            CompactNavRow(
                icon = Icons.AutoMirrored.Filled.CallSplit,
                title = stringResource(R.string.split_title),
                onClick = { onPage(SettingsPage.SPLIT) },
            )
            RowDivider()
            CompactNavRow(
                icon = Icons.Filled.Layers,
                title = stringResource(R.string.proxy_title),
                onClick = { onPage(SettingsPage.PROXY) },
            )
            RowDivider()
            CompactSwitchRow(
                icon = Icons.Filled.Wifi,
                title = stringResource(R.string.set_allow_local_network),
                checked = prefs.allowLan,
                onChange = vm::setAllowLan,
            )
            RowDivider()
            CompactNavRow(
                icon = Icons.Filled.Tune,
                title = stringResource(R.string.mtu_title),
                value = if (prefs.mtu == 0) stringResource(R.string.mtu_auto) else prefs.mtu.toString(),
                onClick = { dialog = "mtu" },
            )
        }

        // Personalize
        CompactSectionHeader(stringResource(R.string.set_personalize))
        Panel {
            CompactNavRow(
                icon = Icons.Filled.Palette,
                title = stringResource(R.string.group_appearance),
                onClick = { onPage(SettingsPage.APPEARANCE) },
            )
            RowDivider()
            CompactNavRow(
                icon = Icons.Filled.Language,
                title = stringResource(R.string.language_title),
                value = languageLabel(prefs.language),
                onClick = { dialog = "language" },
            )
        }

        // Profiles
        CompactSectionHeader(stringResource(R.string.group_profiles))
        ImportProfileCard(onImport = onImport)

        // Tools
        CompactSectionHeader(stringResource(R.string.set_tools))
        Panel {
            CompactNavRow(
                icon = Icons.Filled.BatteryChargingFull,
                title = stringResource(R.string.battery_title),
                value = stringResource(
                    if (device.batteryUnrestricted) R.string.battery_status_unrestricted
                    else R.string.battery_status_optimized,
                ),
                onClick = {
                    if (!ctx.openExternal(DeviceState.batteryListIntent()) &&
                        !ctx.openExternal(DeviceState.appDetailsIntent(ctx))
                    ) {
                        vm.toast(R.string.msg_cannot_open_settings)
                    }
                },
            )
            RowDivider()
            CompactNavRow(
                icon = Icons.Filled.CleaningServices,
                title = stringResource(R.string.clear_cache),
                value = SettingsViewModel.formatBytes(cacheBytes),
                onClick = { dialog = "clear_cache" },
            )
            RowDivider()
            CompactNavRow(
                icon = Icons.Filled.Description,
                title = stringResource(R.string.set_logs_viewer),
                onClick = { onPage(SettingsPage.LOGS) },
            )
            RowDivider()
            CompactNavRow(
                icon = Icons.Filled.Sync,
                title = stringResource(R.string.set_check_updates),
                onClick = { onPage(SettingsPage.UPDATES) },
            )
        }

        // Legal
        CompactSectionHeader(stringResource(R.string.group_legal))
        Panel {
            CompactNavRow(
                icon = Icons.Filled.Description,
                title = stringResource(R.string.privacy_title),
                onClick = { dialog = "privacy" },
            )
        }

        Spacer(Modifier.height(Space.xxl))
    }

    when (dialog) {
        "protocol" -> ChoiceDialog(
            title = stringResource(R.string.set_vpn_protocol),
            options = listOf(
                Triple(ProtocolOption.AUTOMATIC, stringResource(R.string.set_proto_automatic), null),
                Triple(ProtocolOption.WIREGUARD, stringResource(R.string.proto_wireguard), null),
                Triple(ProtocolOption.OPENVPN_UDP, stringResource(R.string.proto_ovpn_udp), null),
                Triple(ProtocolOption.OPENVPN_TCP, stringResource(R.string.proto_ovpn_tcp), null),
                Triple(ProtocolOption.OPENVPN_ANY, stringResource(R.string.proto_ovpn_any), null),
            ),
            selected = currentProtocolOption(prefs),
            onSelect = { opt ->
                vm.setVpnPreference(opt.vpn)
                vm.setTransportPreference(opt.transport)
            },
            onDismiss = { dialog = null },
        )
        "language" -> ChoiceDialog(
            title = stringResource(R.string.language_title),
            options = listOf(AppLanguage.SYSTEM, AppLanguage.ENGLISH, AppLanguage.BENGALI).map {
                Triple(it, languageLabel(it), null)
            },
            selected = prefs.language,
            onSelect = vm::setLanguage,
            onDismiss = { dialog = null },
        )
        "mtu" -> MtuDialog(
            current = prefs.mtu,
            onSave = vm::setMtu,
            onDismiss = { dialog = null },
        )
        "clear_cache" -> ConfirmDialog(
            title = stringResource(R.string.clear_cache),
            message = stringResource(R.string.clear_cache_confirm),
            confirmLabel = stringResource(R.string.clear),
            destructive = true,
            onConfirm = { vm.clearCache(onCacheCleared) },
            onDismiss = { dialog = null },
        )
        "privacy" -> InfoSheet(
            title = stringResource(R.string.privacy_title),
            body = stringResource(R.string.privacy_body),
            onDismiss = { dialog = null },
        )
    }
}

@Composable
private fun CompactSectionHeader(text: String, topPadding: androidx.compose.ui.unit.Dp = Space.lg) {
    Text(
        text = text,
        color = Ov.dim,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = Space.xl, top = topPadding, bottom = Space.xs),
    )
}

@Composable
private fun CompactNavRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.lg, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Ov.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(Space.md))
        Text(
            title,
            color = Ov.text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (!value.isNullOrEmpty()) {
            Text(
                value,
                color = Ov.dim,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(end = Space.xs),
            )
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Ov.faint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun CompactSwitchRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val haptic = LocalHaptic.current
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch) {
                haptic()
                onChange(it)
            }
            .padding(horizontal = Space.lg, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Ov.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(Space.md))
        Text(
            title,
            color = Ov.text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        PremiumSwitch(checked = checked)
    }
}

@Composable
private fun ImportProfileCard(onImport: () -> Unit) {
    val shape = RoundedCornerShape(Corner.lg)
    val accent = Ov.accent
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.10f), Ov.surface)))
            .border(BorderStroke(1.dp, Ov.line), shape)
            .clickable(role = Role.Button, onClick = onImport)
            .padding(horizontal = Space.md, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(OvShape.md)
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Description, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.import_config),
                color = Ov.text,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(R.string.set_import_sub),
                color = Ov.dim,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(Modifier.width(Space.sm))
        Button(
            onClick = onImport,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Ov.onAccent),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            modifier = Modifier.height(36.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.set_import_btn), style = MaterialTheme.typography.labelLarge)
        }
    }
}

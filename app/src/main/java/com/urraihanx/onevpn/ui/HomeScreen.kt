package com.urraihanx.onevpn.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.data.TransportPreference
import com.urraihanx.onevpn.data.VpnPreference
import com.urraihanx.onevpn.vpn.ErrorKind
import com.urraihanx.onevpn.vpn.KillSwitchService
import com.urraihanx.onevpn.vpn.Stage
import com.urraihanx.onevpn.vpn.VpnUiState
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    vpn: VpnUiState,
    list: ListState,
    prefs: Prefs,
    vm: MainViewModel,
    onOpenServers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown: Server? = vpn.server ?: list.selected(prefs.selectedId)
    val killSwitchActive by KillSwitchService.activeFlow.collectAsStateWithLifecycle()
    var showStats by rememberSaveable { mutableStateOf(false) }

    val config = LocalConfiguration.current
    val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val dialSize = if (landscape) {
        (config.screenHeightDp * 0.62f).coerceIn(160f, 260f).dp
    } else {
        minOf(config.screenWidthDp * 0.70f, config.screenHeightDp * 0.34f).coerceIn(180f, 280f).dp
    }

    val onDial = {
        when {
            vpn.stage != Stage.IDLE -> vm.controller.disconnect()
            shown != null -> vm.connect(shown)
            else -> vm.connectFastest()
        }
        Unit
    }

    val pref = listOfNotNull(
        prefs.vpnPreference.takeIf { it != VpnPreference.AUTO }?.label,
        prefs.transportPreference.takeIf { it != TransportPreference.AUTO }?.label,
    ).joinToString(" · ")

    val hero: @Composable () -> Unit = {
        Hero(vpn = vpn, dialSize = dialSize, onDial = onDial)
    }
    val details: @Composable () -> Unit = {
        Details(
            vpn = vpn,
            list = list,
            shown = shown,
            pref = pref,
            onOpenServers = onOpenServers,
            onQuickConnect = { vm.connectFastest() },
            onDisconnect = { vm.controller.disconnect() },
            onOpenStats = { showStats = true },
        )
    }

    Column(modifier.fillMaxSize()) {
        BrandBar()
        AnimatedVisibility(
            visible = killSwitchActive && vpn.isIdle,
            enter = fadeIn(tween(motionMs(Motion.base))) + slideInVertically(tween(motionMs(Motion.base))) { -it / 2 },
            exit = fadeOut(tween(motionMs(Motion.fast))) + slideOutVertically(tween(motionMs(Motion.fast))) { -it / 2 },
        ) {
            KillSwitchBanner(
                onReconnect = { shown?.let { vm.connect(it) } ?: vm.connectFastest() },
                onUnblock = { vm.controller.releaseKillSwitch() },
                modifier = Modifier.padding(horizontal = Space.gutter, vertical = Space.sm),
            )
        }
        AnimatedVisibility(
            visible = vpn.error != null,
            enter = fadeIn(tween(motionMs(Motion.base))) + slideInVertically(tween(motionMs(Motion.base))) { -it / 2 },
            exit = fadeOut(tween(motionMs(Motion.fast))) + slideOutVertically(tween(motionMs(Motion.fast))) { -it / 2 },
        ) {
            ErrorCard(
                message = vpn.error.orEmpty(),
                onDismiss = { vm.controller.dismissError() },
                onRetry = if (vpn.errorKind != ErrorKind.PERMISSION) {
                    {
                        vm.controller.dismissError()
                        shown?.let { vm.connect(it) }
                    }
                } else {
                    null
                },
                modifier = Modifier.padding(horizontal = Space.gutter, vertical = Space.sm),
            )
        }

        if (landscape) {
            Row(Modifier.fillMaxSize().padding(horizontal = Space.gutter)) {
                Column(
                    Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) { hero() }
                Spacer(Modifier.width(Space.xxl))
                Column(
                    Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center,
                ) { details() }
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Space.gutter),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                hero()
                Spacer(Modifier.height(Space.xl))
                details()
                Spacer(Modifier.height(Space.xxl))
            }
        }
    }

    if (showStats) {
        StatsSheet(vpn = vpn, shown = shown, onDismiss = { showStats = false })
    }
}

@Composable
private fun BrandBar() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.gutter, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.logo),
            contentDescription = null,
            modifier = Modifier.size(30.dp),
        )
        Spacer(Modifier.width(Space.md))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = Ov.text)
    }
}

@Composable
private fun Hero(vpn: VpnUiState, dialSize: Dp, onDial: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(Space.sm))
        ConnectDial(
            stage = vpn.stage,
            onClick = onDial,
            size = dialSize,
            description = stringResource(if (vpn.stage == Stage.IDLE) R.string.connect else R.string.action_disconnect),
        )
        Spacer(Modifier.height(Space.md))
        StatusHeader(vpn)
        SessionTimer(vpn)
    }
}

@Composable
private fun StatusHeader(vpn: VpnUiState) {
    val inMs = motionMs(Motion.base)
    val outMs = motionMs(Motion.fast)
    AnimatedContent(
        targetState = vpn.stage,
        transitionSpec = {
            (fadeIn(tween(inMs)) + slideInVertically(tween(inMs)) { it / 3 }) togetherWith
                (fadeOut(tween(outMs)) + slideOutVertically(tween(outMs)) { -it / 3 })
        },
        label = "status",
    ) { stage ->
        val (title, color) = when (stage) {
            Stage.IDLE -> stringResource(R.string.status_not_protected) to Ov.text
            Stage.PREPARING -> stringResource(R.string.status_preparing) to Ov.accent
            Stage.CONNECTING -> stringResource(R.string.status_connecting) to Ov.accent
            Stage.AUTHENTICATING -> stringResource(R.string.status_authenticating) to Ov.accent
            Stage.RECONNECTING -> stringResource(R.string.status_reconnecting) to Ov.amber
            Stage.CONNECTED -> stringResource(R.string.status_protected) to Ov.emerald
            Stage.DISCONNECTING -> stringResource(R.string.status_disconnecting) to Ov.amber
        }
        val detail = when {
            vpn.detail.isNotEmpty() -> vpn.detail
            stage == Stage.IDLE -> stringResource(R.string.status_hint_idle)
            stage == Stage.CONNECTED -> stringResource(R.string.status_hint_connected)
            else -> ""
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = color, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
            Text(
                detail,
                color = Ov.dim,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.heightIn(min = Space.xxl).padding(top = Space.xs),
            )
        }
    }
}

@Composable
private fun SessionTimer(vpn: VpnUiState) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(vpn.connectedAtMs, vpn.isConnected) {
        while (vpn.isConnected) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    AnimatedVisibility(
        visible = vpn.isConnected,
        enter = fadeIn(tween(motionMs(Motion.base))),
        exit = fadeOut(tween(motionMs(Motion.fast))),
    ) {
        val seconds = if (vpn.connectedAtMs > 0) (now - vpn.connectedAtMs) / 1000 else 0L
        Text(
            formatDuration(seconds),
            color = Ov.text,
            style = OvType.numericLarge,
            modifier = Modifier.padding(top = Space.xs),
        )
    }
}

@Composable
private fun Details(
    vpn: VpnUiState,
    list: ListState,
    shown: Server?,
    pref: String,
    onOpenServers: () -> Unit,
    onQuickConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenStats: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        ServerCard(shown = shown, vpn = vpn, onClick = onOpenServers)

        Spacer(Modifier.height(Space.md))

        if (vpn.isIdle) {
            SecondaryButton(
                label = if (pref.isEmpty()) stringResource(R.string.quick_connect)
                else stringResource(R.string.quick_connect_with, pref),
                onClick = onQuickConnect,
                enabled = list.all.isNotEmpty(),
                icon = Icons.Filled.Bolt,
                color = Ov.accent,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            SecondaryButton(
                label = stringResource(R.string.action_disconnect),
                onClick = onDisconnect,
                enabled = vpn.stage != Stage.DISCONNECTING,
                icon = Icons.Filled.PowerSettingsNew,
                color = Ov.alert,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(Space.lg))

        TrafficPanel(vpn, onClick = onOpenStats)
    }
}

@Composable
private fun ServerCard(shown: Server?, vpn: VpnUiState, onClick: () -> Unit) {
    val enabled = vpn.isIdle
    val source = remember { MutableInteractionSource() }
    val scale = rememberPressScale(source, 0.98f)
    val inMs = motionMs(Motion.base)
    val outMs = motionMs(Motion.fast)
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(OvShape.lg)
            .background(Ov.surface)
            .border(1.dp, Ov.line, OvShape.lg)
            .clickable(
                interactionSource = source,
                indication = androidx.compose.foundation.LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlagBox(shown?.flag ?: "🌐", size = 44.dp)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            AnimatedContent(
                targetState = shown?.id,
                transitionSpec = {
                    fadeIn(tween(inMs)) togetherWith fadeOut(tween(outMs))
                },
                label = "serverName",
            ) { _ ->
                Column {
                    Text(
                        shown?.country ?: stringResource(R.string.no_server_selected),
                        color = Ov.text,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        shown?.let { it.city.ifBlank { it.name } } ?: stringResource(R.string.pick_a_server),
                        color = Ov.dim,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (shown != null) {
            Spacer(Modifier.width(Space.sm))
            Column(horizontalAlignment = Alignment.End) {
                PingLabel(shown.pingMs)
                Spacer(Modifier.height(Space.xxs))
                ProtocolBadge(shown)
            }
        }
        if (enabled) {
            Spacer(Modifier.width(Space.xs))
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Ov.faint)
        }
    }
}

@Composable
private fun TrafficPanel(vpn: VpnUiState, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(OvShape.lg)
            .background(Ov.surface)
            .border(1.dp, Ov.line, OvShape.lg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(Space.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatBlock(
                label = stringResource(R.string.stat_download),
                value = formatSpeed(vpn.speedIn),
                sub = stringResource(R.string.total_bytes, formatBytes(vpn.bytesIn)),
                labelColor = Ov.accent,
                modifier = Modifier.weight(1f),
            )
            StatBlock(
                label = stringResource(R.string.stat_upload),
                value = formatSpeed(vpn.speedOut),
                sub = stringResource(R.string.total_bytes, formatBytes(vpn.bytesOut)),
                labelColor = Ov.emerald,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.Filled.ChevronRight, contentDescription = stringResource(R.string.view_details), tint = Ov.faint)
        }
        Spacer(Modifier.height(Space.md))
        Box(Modifier.fillMaxWidth().height(86.dp)) {
            SpeedGraph(
                download = vpn.speedInHistory,
                upload = vpn.speedOutHistory,
                modifier = Modifier.fillMaxSize(),
            )
            if (vpn.speedInHistory.size < 2) {
                Text(
                    stringResource(if (vpn.isConnected) R.string.stats_collecting else R.string.stats_idle),
                    color = Ov.faint,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

@Composable
private fun KillSwitchBanner(
    onReconnect: () -> Unit,
    onUnblock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(OvShape.lg)
            .background(Ov.amber.copy(alpha = Tint.soft))
            .border(1.dp, Ov.amber.copy(alpha = Tint.border), OvShape.lg)
            .padding(start = Space.lg, end = Space.sm, top = Space.md, bottom = Space.xs),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Filled.GppMaybe,
                contentDescription = null,
                tint = Ov.amber,
                modifier = Modifier.padding(top = 2.dp).size(IconSize.md),
            )
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.kill_switch_notification_title),
                    color = Ov.text,
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(R.string.kill_switch_notification_text),
                    color = Ov.dim,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onUnblock) {
                Text(stringResource(R.string.action_unblock), color = Ov.dim, style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = onReconnect) {
                Text(stringResource(R.string.action_reconnect), color = Ov.accent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

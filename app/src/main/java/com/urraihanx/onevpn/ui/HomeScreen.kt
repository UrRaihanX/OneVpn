package com.urraihanx.onevpn.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.Server
import com.urraihanx.onevpn.data.TransportPreference
import com.urraihanx.onevpn.data.VpnPreference
import com.urraihanx.onevpn.vpn.ErrorKind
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.logo),
                contentDescription = null,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.size(10.dp))
            Text("OneVPN", style = MaterialTheme.typography.headlineMedium, color = Ov.text)
        }

        Spacer(Modifier.height(22.dp))

        StatusHeader(vpn)

        Spacer(Modifier.height(10.dp))

        ConnectDial(
            stage = vpn.stage,
            onClick = {
                when {
                    vpn.stage != Stage.IDLE -> vm.controller.disconnect()
                    shown != null -> vm.connect(shown)
                    else -> vm.connectFastest()
                }
            },
        )

        Spacer(Modifier.height(8.dp))

        SessionTimer(vpn)

        Spacer(Modifier.height(14.dp))

        ServerCard(shown = shown, vpn = vpn, onClick = onOpenServers)

        Spacer(Modifier.height(10.dp))

        OutlinedButton(
            onClick = { vm.connectFastest() },
            enabled = vpn.isIdle && list.all.isNotEmpty(),
            border = BorderStroke(1.dp, Ov.line),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val pref = listOfNotNull(
                prefs.vpnPreference.takeIf { it != VpnPreference.AUTO }?.label,
                prefs.transportPreference.takeIf { it != TransportPreference.AUTO }?.label,
            ).joinToString(" \u00B7 ")
            Text(
                if (pref.isEmpty()) "Smart Fastest" else "Smart Fastest \u00B7 $pref",
                color = if (vpn.isIdle) Ov.accent else Ov.faint,
            )
        }

        Spacer(Modifier.height(16.dp))

        TrafficPanel(vpn)

        AnimatedVisibility(
            visible = vpn.error != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            ErrorBanner(vpn = vpn, onDismiss = { vm.controller.dismissError() }, onRetry = {
                vm.controller.dismissError()
                shown?.let { vm.connect(it) }
            })
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatusHeader(vpn: VpnUiState) {
    AnimatedContent(
        targetState = vpn.stage,
        transitionSpec = {
            (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 3 }) togetherWith
                (fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 3 })
        },
        label = "status",
    ) { stage ->
        val (title, color) = when (stage) {
            Stage.IDLE -> "NOT PROTECTED" to Ov.dim
            Stage.PREPARING -> "PREPARING" to Ov.accent
            Stage.CONNECTING -> "CONNECTING" to Ov.accent
            Stage.AUTHENTICATING -> "AUTHENTICATING" to Ov.accent
            Stage.RECONNECTING -> "RECONNECTING" to Ov.amber
            Stage.CONNECTED -> "PROTECTED" to Ov.emerald
            Stage.DISCONNECTING -> "DISCONNECTING" to Ov.amber
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                title,
                color = color,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
            )
            val detail = when {
                vpn.detail.isNotEmpty() -> vpn.detail
                stage == Stage.IDLE -> "Tap the shield to connect"
                else -> ""
            }
            Text(
                detail,
                color = Ov.faint,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.height(18.dp),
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
    val seconds = if (vpn.isConnected && vpn.connectedAtMs > 0) (now - vpn.connectedAtMs) / 1000 else 0L
    Text(
        formatDuration(seconds),
        color = if (vpn.isConnected) Ov.text else Ov.faint,
        style = MaterialTheme.typography.titleMedium,
        letterSpacing = 3.sp,
    )
}

@Composable
private fun ServerCard(shown: Server?, vpn: VpnUiState, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Ov.surface),
        border = BorderStroke(1.dp, Ov.line),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = vpn.isIdle, onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shown?.flag ?: "🌐", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                AnimatedContent(targetState = shown?.id, label = "serverName") { _ ->
                    Column {
                        Text(
                            shown?.country ?: "No server selected",
                            color = Ov.text,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            shown?.name ?: "Open the list to pick one",
                            color = Ov.faint,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (shown != null) {
                ProtocolBadge(shown)
                Spacer(Modifier.size(8.dp))
                PingLabel(shown.pingMs)
            }
        }
    }
}

@Composable
private fun TrafficPanel(vpn: VpnUiState) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Ov.surface),
        border = BorderStroke(1.dp, Ov.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth()) {
                SpeedStat("DOWNLOAD", vpn.speedIn, vpn.bytesIn, Ov.accent, Modifier.weight(1f))
                SpeedStat("UPLOAD", vpn.speedOut, vpn.bytesOut, Ov.emerald, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(86.dp)) {
                SpeedGraph(
                    download = vpn.speedInHistory,
                    upload = vpn.speedOutHistory,
                    modifier = Modifier.fillMaxSize(),
                )
                if (vpn.speedInHistory.size < 2) {
                    Text(
                        if (vpn.isConnected) "Collecting samples…" else "Live speed appears here",
                        color = Ov.faint,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedStat(label: String, speed: Long, total: Long, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = color, style = MaterialTheme.typography.labelSmall)
        Text(formatSpeed(speed), color = Ov.text, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.total_bytes, formatBytes(total)), color = Ov.faint, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ErrorBanner(vpn: VpnUiState, onDismiss: () -> Unit, onRetry: () -> Unit) {
    val message = vpn.error ?: return
    Card(
        colors = CardDefaults.cardColors(containerColor = Ov.alert.copy(alpha = 0.12f)),
        border = BorderStroke(1.dp, Ov.alert.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(message, color = Ov.text, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.dismiss), color = Ov.dim) }
                if (vpn.errorKind != ErrorKind.PERMISSION) {
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.retry), color = Ov.accent) }
                }
            }
        }
    }
}

package com.urraihanx.onevpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.vpn.VpnUiState
import kotlinx.coroutines.delay

@Composable
fun ActivityScreen(
    vpn: VpnUiState,
    vm: MainViewModel,
    modifier: Modifier = Modifier,
) {
    val leak by vm.leakTest.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(vpn.isConnected, vpn.connectedAtMs) {
        while (vpn.isConnected) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    // Leak checks are manual. Opening this screen never contacts test services.
    val expectedDns = prefs.effectiveDns()
    val localDnsMatches = expectedDns.isNotEmpty() &&
        leak.dnsServers.isNotEmpty() &&
        leak.dnsServers.all { it in expectedDns }
    val localDnsOk = leak.dnsServers.isEmpty() || expectedDns.isEmpty() || localDnsMatches
    val dnsStatus = when {
        !vpn.isConnected -> R.string.leak_status_vpn_off
        leak.externalDnsLeaking == false && localDnsOk -> R.string.leak_dns_safe
        leak.externalDnsLeaking == true && localDnsOk &&
            leak.resolversSafeForTunnel(expectedDns, vpn.server?.country.orEmpty()) -> R.string.leak_dns_safe
        leak.externalDnsLeaking == true || leak.externalDnsLeaking == false -> R.string.leak_dns_warning
        else -> R.string.leak_status_unverified
    }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        item {
            Text(
                stringResource(R.string.activity_title),
                style = MaterialTheme.typography.headlineLarge,
                color = Ov.text,
                modifier = Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.md, bottom = Space.xs),
            )
        }

        if (vpn.isConnected) {
            item {
                Column(
                    Modifier
                        .padding(horizontal = Space.lg)
                        .fillMaxWidth()
                        .clip(OvShape.xl)
                        .background(Ov.surface)
                        .border(1.dp, Ov.emerald.copy(alpha = Tint.border), OvShape.xl)
                        .padding(Space.lg),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FlagBox(vpn.server?.flag ?: "🌐", size = 44.dp)
                        Spacer(Modifier.width(Space.md))
                        Column(Modifier.weight(1f)) {
                            Text(
                                vpn.server?.country.orEmpty(),
                                color = Ov.text,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                formatDuration(if (vpn.connectedAtMs > 0) (now - vpn.connectedAtMs) / 1000 else 0),
                                color = Ov.dim,
                                style = OvType.numericSmall,
                            )
                        }
                        StatusPill(stringResource(R.string.live_session), Ov.emerald)
                    }
                    Spacer(Modifier.height(Space.lg))
                    Row(Modifier.fillMaxWidth()) {
                        StatBlock(stringResource(R.string.stat_downloaded), formatBytes(vpn.bytesIn), Modifier.weight(1f), labelColor = Ov.accent)
                        StatBlock(stringResource(R.string.stat_uploaded), formatBytes(vpn.bytesOut), Modifier.weight(1f), labelColor = Ov.emerald)
                    }
                }
            }
        }

        // IP & Location Card
        item {
            Column(
                Modifier
                    .padding(horizontal = Space.lg)
                    .fillMaxWidth()
                    .clip(OvShape.xl)
                    .background(Ov.surface)
                    .border(
                        1.dp,
                        if (vpn.isConnected) Ov.emerald.copy(alpha = Tint.border) else Ov.line,
                        OvShape.xl,
                    )
                    .padding(Space.lg),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Public,
                        contentDescription = null,
                        tint = if (vpn.isConnected) Ov.emerald else Ov.accent,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(Space.sm))
                    Text(
                        stringResource(R.string.leak_ip_title),
                        color = Ov.text,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        stringResource(if (vpn.isConnected) R.string.leak_status_protected else R.string.leak_status_exposed),
                        if (vpn.isConnected) Ov.emerald else Ov.amber,
                    )
                }
                Spacer(Modifier.height(Space.md))
                if (leak.checking && leak.publicIp.isEmpty()) {
                    Text(stringResource(R.string.leak_checking), color = Ov.dim, style = MaterialTheme.typography.bodyMedium)
                } else if (leak.error != null && leak.publicIp.isEmpty()) {
                    Text(stringResource(R.string.leak_error), color = Ov.alert, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        leak.publicIp.ifEmpty { "—" },
                        color = Ov.text,
                        style = OvType.numericMedium,
                    )
                    if (leak.location.isNotBlank()) {
                        Spacer(Modifier.height(Space.xs))
                        LeakMetaRow(stringResource(R.string.leak_location), leak.location)
                    }
                    if (leak.isp.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        LeakMetaRow(stringResource(R.string.leak_isp), leak.isp)
                    }
                }
            }
        }

        // DNS Leak Test Card
        item {
            Column(
                Modifier
                    .padding(horizontal = Space.lg)
                    .fillMaxWidth()
                    .clip(OvShape.xl)
                    .background(Ov.surface)
                    .border(1.dp, Ov.line, OvShape.xl)
                    .padding(Space.lg),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Dns,
                        contentDescription = null,
                        tint = Ov.accent,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(Space.sm))
                    Text(
                        stringResource(R.string.leak_dns_title),
                        color = Ov.text,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        stringResource(
                            dnsStatus,
                        ),
                        when (dnsStatus) {
                            R.string.leak_dns_safe -> Ov.emerald
                            R.string.leak_dns_warning -> Ov.alert
                            else -> Ov.amber
                        },
                    )
                }
                Spacer(Modifier.height(Space.md))
                val shownDns = when {
                    leak.externalDns.isNotEmpty() -> leak.externalDns.joinToString(", ") { it.display() }
                    leak.dnsServers.isNotEmpty() -> leak.dnsServers.joinToString("  ·  ")
                    expectedDns.isNotEmpty() && vpn.isConnected -> expectedDns.joinToString("  ·  ")
                    else -> "—"
                }
                LeakMetaRow(stringResource(R.string.leak_dns_active), shownDns, maxLines = 3)
                if (!leak.checking && leak.publicIp.isEmpty() && leak.error == null) {
                    Spacer(Modifier.height(Space.xs))
                    Text(stringResource(R.string.leak_idle), color = Ov.dim, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(4.dp))
                val ipv6Status = when {
                    leak.checking && leak.ipv6Address.isEmpty() -> stringResource(R.string.leak_checking)
                    leak.checkedAtMs == 0L -> "—"
                    leak.ipv6Address.isNotBlank() -> stringResource(R.string.leak_ipv6_exposed, leak.ipv6Address)
                    else -> stringResource(R.string.leak_ipv6_blocked)
                }
                LeakMetaRow(
                    stringResource(R.string.leak_ipv6_label),
                    ipv6Status,
                )
            }
        }

        // Run Test Button
        item {
            Button(
                onClick = vm::runLeakTest,
                enabled = !leak.checking,
                shape = OvShape.md,
                colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.lg)
                    .height(48.dp),
            ) {
                if (leak.checking) {
                    CircularProgressIndicator(
                        color = Ov.onAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Space.sm))
                    Text(stringResource(R.string.leak_run_test), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun LeakMetaRow(label: String, value: String, maxLines: Int = 1) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = if (maxLines > 1) Alignment.Top else Alignment.CenterVertically,
    ) {
        Text(label, color = Ov.faint, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(Space.sm))
        Text(
            value,
            color = Ov.dim,
            style = MaterialTheme.typography.bodySmall,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

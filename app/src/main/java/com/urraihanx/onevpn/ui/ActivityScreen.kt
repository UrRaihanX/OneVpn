package com.urraihanx.onevpn.ui

import androidx.compose.foundation.BorderStroke
import com.urraihanx.onevpn.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.data.SessionRecord
import com.urraihanx.onevpn.vpn.VpnUiState
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

@Composable
fun ActivityScreen(
    vpn: VpnUiState,
    history: List<SessionRecord>,
    vm: MainViewModel,
    modifier: Modifier = Modifier,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(vpn.isConnected, vpn.connectedAtMs) {
        while (vpn.isConnected) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
        item { PageHeader("Activity", onBack = null) }

        if (vpn.isConnected) {
            item {
                Panel(Modifier.padding(top = 4.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.live_session), color = Ov.emerald, style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${vpn.server?.flag.orEmpty()} ${vpn.server?.country.orEmpty()}".trim(),
                            color = Ov.text,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            formatDuration(if (vpn.connectedAtMs > 0) (now - vpn.connectedAtMs) / 1000 else 0),
                            color = Ov.dim,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Stat("DOWNLOADED", formatBytes(vpn.bytesIn), Modifier.weight(1f))
                            Stat("UPLOADED", formatBytes(vpn.bytesOut), Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            item {
                Panel(Modifier.padding(top = 12.dp)) {
                    Row(Modifier.padding(16.dp)) {
                        Stat("SESSIONS", history.size.toString(), Modifier.weight(1f))
                        Stat("TOTAL TIME", formatDuration(history.sumOf { it.durationSec }), Modifier.weight(1f))
                        Stat("DATA", formatBytes(history.sumOf { it.bytesIn + it.bytesOut }), Modifier.weight(1f))
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.history), color = Ov.accent, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = vm::clearHistory, border = BorderStroke(1.dp, Ov.line)) {
                        Text(stringResource(R.string.clear), color = Ov.dim, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            items(history, key = { it.startedAtMs }) { r ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Ov.surface),
                    border = BorderStroke(1.dp, Ov.line),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(r.flag, style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.country.ifEmpty { r.serverName }, color = Ov.text, style = MaterialTheme.typography.titleSmall)
                            Text(
                                dateFormat.format(Date(r.startedAtMs)) + " · " + r.type,
                                color = Ov.faint,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatDuration(r.durationSec), color = Ov.text, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "↓ ${formatBytes(r.bytesIn)}  ↑ ${formatBytes(r.bytesOut)}",
                                color = Ov.faint,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        } else if (!vpn.isConnected) {
            item { Hint("No sessions yet. Connect once and your history shows up here.") }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Ov.faint, style = MaterialTheme.typography.labelSmall)
        Text(value, color = Ov.text, style = MaterialTheme.typography.titleMedium)
    }
}

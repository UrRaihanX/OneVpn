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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Timeline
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.R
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
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        item {
            Text(
                stringResource(R.string.activity_title),
                style = MaterialTheme.typography.headlineLarge,
                color = Ov.text,
                modifier = Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.md, bottom = Space.sm),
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

        if (history.isNotEmpty()) {
            item {
                Row(
                    Modifier
                        .padding(horizontal = Space.lg)
                        .fillMaxWidth()
                        .clip(OvShape.lg)
                        .background(Ov.surface)
                        .border(1.dp, Ov.line, OvShape.lg)
                        .padding(Space.lg),
                ) {
                    StatBlock(stringResource(R.string.activity_sessions), history.size.toString(), Modifier.weight(1f))
                    StatBlock(stringResource(R.string.activity_total_time), formatDuration(history.sumOf { it.durationSec }), Modifier.weight(1.3f))
                    StatBlock(stringResource(R.string.activity_data), formatBytes(history.sumOf { it.bytesIn + it.bytesOut }), Modifier.weight(1.2f))
                }
            }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = Space.gutter, end = Space.sm, top = Space.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.history),
                        color = Ov.text,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { confirmClear = true }) {
                        Text(stringResource(R.string.clear), color = Ov.accent, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            items(history, key = { it.startedAtMs }) { r ->
                Row(
                    Modifier
                        .padding(horizontal = Space.lg)
                        .fillMaxWidth()
                        .clip(OvShape.lg)
                        .background(Ov.surface)
                        .border(1.dp, Ov.line, OvShape.lg)
                        .padding(Space.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlagBox(r.flag, size = 40.dp)
                    Spacer(Modifier.width(Space.md))
                    Column(Modifier.weight(1f)) {
                        Text(
                            r.country.ifEmpty { r.serverName },
                            color = Ov.text,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            dateFormat.format(Date(r.startedAtMs)) + ", " + r.type,
                            color = Ov.dim,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(Space.sm))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(formatDuration(r.durationSec), color = Ov.text, style = OvType.numericSmall)
                        Text(
                            formatBytes(r.bytesIn + r.bytesOut),
                            color = Ov.dim,
                            style = OvType.numericSmall,
                        )
                    }
                }
            }
        } else if (!vpn.isConnected) {
            item {
                EmptyState(
                    icon = Icons.Filled.Timeline,
                    title = stringResource(R.string.activity_empty_title),
                    body = stringResource(R.string.activity_empty_body),
                )
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.clear_history),
            message = stringResource(R.string.clear_history_confirm),
            confirmLabel = stringResource(R.string.clear),
            destructive = true,
            onConfirm = vm::clearHistory,
            onDismiss = { confirmClear = false },
        )
    }
}

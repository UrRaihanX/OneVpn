package com.urraihanx.onevpn.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.BuildConfig
import com.urraihanx.onevpn.data.ConfigTools

@Composable
fun SettingsScreen(
    list: ListState,
    vm: MainViewModel,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Text(
            "Settings",
            style = MaterialTheme.typography.headlineMedium,
            color = Ov.text,
            modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 14.dp),
        )

        Section("Import profile") {
            Text(
                "Add your own OpenVPN (.ovpn) or WireGuard (.conf) file. The type is detected automatically.",
                color = Ov.dim,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onImport,
                colors = ButtonDefaults.buttonColors(containerColor = Ov.cyan, contentColor = Ov.onAccent),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("  Import .conf / .ovpn", style = MaterialTheme.typography.labelLarge)
            }
        }

        Spacer(Modifier.height(14.dp))

        Section("Connection") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Auto reconnect", color = Ov.text, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Retry up to 3 times if a live connection drops while the app is open.",
                        color = Ov.faint,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = list.autoReconnect,
                    onCheckedChange = vm::setAutoReconnect,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = Ov.cyan,
                        checkedThumbColor = Ov.onAccent,
                        uncheckedTrackColor = Ov.raised,
                        uncheckedThumbColor = Ov.dim,
                        uncheckedBorderColor = Ov.line,
                    ),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Section("DNS (OpenVPN)") {
            Text(
                "Adds resolvers to OpenVPN profiles. WireGuard uses the DNS line in its own config.",
                color = Ov.faint,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(10.dp))
            val options = listOf("off") + ConfigTools.dnsPresets.keys
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { key ->
                            FilterChip(
                                selected = list.dnsPreset == key,
                                onClick = { vm.setDns(key) },
                                label = {
                                    Text(
                                        key.replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Ov.surface,
                                    labelColor = Ov.dim,
                                    selectedContainerColor = Ov.cyan.copy(alpha = 0.18f),
                                    selectedLabelColor = Ov.cyan,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = list.dnsPreset == key,
                                    borderColor = Ov.line,
                                    selectedBorderColor = Ov.cyan.copy(alpha = 0.6f),
                                ),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Section("About") {
            Text("OneVPN ${BuildConfig.VERSION_NAME}", color = Ov.text, style = MaterialTheme.typography.titleSmall)
            Text(
                "OpenVPN and WireGuard. Servers sync from UrRaihanX/OneVpnServer.",
                color = Ov.faint,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Ov.surface),
        border = BorderStroke(1.dp, Ov.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title.uppercase(), color = Ov.cyan, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

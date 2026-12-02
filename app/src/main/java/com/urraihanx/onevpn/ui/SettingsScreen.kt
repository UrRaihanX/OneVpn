package com.urraihanx.onevpn.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.BuildConfig
import com.urraihanx.onevpn.data.ConfigTools
import com.urraihanx.onevpn.data.DNS_CUSTOM
import com.urraihanx.onevpn.data.DNS_OFF
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.SplitMode
import com.urraihanx.onevpn.data.ThemeMode
import com.urraihanx.onevpn.data.TransportPreference
import com.urraihanx.onevpn.data.VpnPreference
import com.urraihanx.onevpn.data.VpnType

enum class SettingsPage { HUB, PROTOCOL, DNS, SPLIT, APPEARANCE }

@Composable
fun SettingsScreen(
    page: SettingsPage,
    onPage: (SettingsPage) -> Unit,
    prefs: Prefs,
    list: ListState,
    vm: MainViewModel,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val back = { onPage(SettingsPage.HUB) }
    Column(modifier.fillMaxSize()) {
        when (page) {
            SettingsPage.HUB -> Hub(prefs, onPage, vm, list, onImport)
            SettingsPage.PROTOCOL -> ProtocolPage(prefs, list, vm, back)
            SettingsPage.DNS -> DnsPage(prefs, list, vm, back)
            SettingsPage.SPLIT -> SplitPage(prefs, list, vm, back)
            SettingsPage.APPEARANCE -> AppearancePage(prefs, vm, back)
        }
    }
}

// ---- summaries shown under each hub row -----------------------------------

private fun protocolSummary(p: Prefs): String {
    val parts = listOfNotNull(
        p.vpnPreference.takeIf { it != VpnPreference.AUTO }?.label,
        p.transportPreference.takeIf { it != TransportPreference.AUTO }?.label,
    )
    return if (parts.isEmpty()) "Automatic" else parts.joinToString(" · ")
}

private fun dnsSummary(p: Prefs): String = when (p.dnsMode) {
    DNS_OFF -> "Off · using the server's DNS"
    DNS_CUSTOM -> p.dnsServers().joinToString(", ").ifEmpty { "Custom · not set" }
    else -> p.dnsMode.replaceFirstChar { it.uppercase() } + " · " + ConfigTools.dnsPresets[p.dnsMode].orEmpty().joinToString(", ")
}

private fun splitSummary(p: Prefs): String = when {
    p.splitMode == SplitMode.OFF -> "Off"
    p.splitApps.isEmpty() -> "${p.splitMode.label} · pick apps"
    else -> "${p.splitMode.label} · ${p.splitApps.size} ${if (p.splitApps.size == 1) "app" else "apps"}"
}

private fun appearanceSummary(p: Prefs): String = "${p.theme.label} · ${accentFor(p.accent).label}"

// ---- hub ------------------------------------------------------------------

@Composable
private fun Hub(
    prefs: Prefs,
    onPage: (SettingsPage) -> Unit,
    vm: MainViewModel,
    list: ListState,
    onImport: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader("Settings", onBack = null)
        ReconnectBanner(list.pendingReconnect, vm::reconnectNow)

        SectionLabel("Connection")
        Panel {
            NavRow(Icons.Filled.Tune, "Protocol", protocolSummary(prefs)) { onPage(SettingsPage.PROTOCOL) }
            RowDivider()
            NavRow(Icons.Filled.Dns, "Custom DNS", dnsSummary(prefs)) { onPage(SettingsPage.DNS) }
            RowDivider()
            NavRow(Icons.Filled.CallSplit, "Split tunneling", splitSummary(prefs)) { onPage(SettingsPage.SPLIT) }
            RowDivider()
            SwitchRow(
                title = "Auto reconnect",
                subtitle = "Retry up to 3 times if a live connection drops while the app is open.",
                checked = prefs.autoReconnect,
                onChange = vm::setAutoReconnect,
            )
        }

        SectionLabel("Personalize")
        Panel {
            NavRow(Icons.Filled.Palette, "Appearance", appearanceSummary(prefs)) { onPage(SettingsPage.APPEARANCE) }
        }

        SectionLabel("Profiles")
        Panel {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "Add your own OpenVPN (.ovpn) or WireGuard (.conf) file. The type is detected automatically.",
                    color = Ov.dim,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onImport,
                    colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("  Import .conf / .ovpn", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        SectionLabel("About")
        Panel {
            Column(Modifier.padding(16.dp)) {
                Text("OneVPN ${BuildConfig.VERSION_NAME}", color = Ov.text, style = MaterialTheme.typography.titleSmall)
                Text(
                    "OpenVPN and WireGuard. Servers sync from UrRaihanX/OneVpnServer.",
                    color = Ov.faint,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---- protocol -------------------------------------------------------------

@Composable
private fun ProtocolPage(prefs: Prefs, list: ListState, vm: MainViewModel, onBack: () -> Unit) {
    val openCount = list.all.count { it.vpnType == VpnType.OPENVPN }
    val wgCount = list.all.count { it.vpnType == VpnType.WIREGUARD }
    val udp = list.all.count { it.transport == "UDP" }
    val tcp = list.all.count { it.transport == "TCP" }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader("Protocol", onBack)

        SectionLabel("VPN protocol")
        Panel {
            ChoiceRow("Automatic", "Best server wins, whichever protocol it speaks.", prefs.vpnPreference == VpnPreference.AUTO) {
                vm.setVpnPreference(VpnPreference.AUTO)
            }
            RowDivider()
            ChoiceRow("OpenVPN", "$openCount servers. Works almost everywhere, UDP or TCP.", prefs.vpnPreference == VpnPreference.OPENVPN) {
                vm.setVpnPreference(VpnPreference.OPENVPN)
            }
            RowDivider()
            ChoiceRow(
                "WireGuard",
                if (wgCount == 0) "No WireGuard servers yet. Import a .conf from the Settings page." else "$wgCount servers. Lighter and faster, UDP only.",
                prefs.vpnPreference == VpnPreference.WIREGUARD,
            ) { vm.setVpnPreference(VpnPreference.WIREGUARD) }
        }

        SectionLabel("Transport")
        Panel {
            ChoiceRow("Automatic", "Use whatever the server offers.", prefs.transportPreference == TransportPreference.AUTO) {
                vm.setTransportPreference(TransportPreference.AUTO)
            }
            RowDivider()
            ChoiceRow("UDP", "$udp servers. Fastest. Some networks block it.", prefs.transportPreference == TransportPreference.UDP) {
                vm.setTransportPreference(TransportPreference.UDP)
            }
            RowDivider()
            ChoiceRow("TCP", "$tcp servers. Slower, but gets through strict firewalls.", prefs.transportPreference == TransportPreference.TCP) {
                vm.setTransportPreference(TransportPreference.TCP)
            }
        }

        Hint(
            "These pick the server for Smart Fastest and one-tap connect, and set the starting filter on Locations. " +
                "If nothing reachable matches, the best server overall is used. Choosing a server by hand always uses that server's own protocol.",
        )
        Spacer(Modifier.height(24.dp))
    }
}

// ---- custom DNS -----------------------------------------------------------

@Composable
private fun DnsPage(prefs: Prefs, list: ListState, vm: MainViewModel, onBack: () -> Unit) {
    var primary by rememberSaveable { mutableStateOf(prefs.customDns1) }
    var secondary by rememberSaveable { mutableStateOf(prefs.customDns2) }
    var editingCustom by rememberSaveable { mutableStateOf(prefs.dnsMode == DNS_CUSTOM) }

    val primaryOk = ConfigTools.isValidDns(primary)
    val secondaryOk = secondary.isBlank() || ConfigTools.isValidDns(secondary)
    val canSave = primaryOk && secondaryOk
    val active = prefs.dnsServers()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader("Custom DNS", onBack)
        ReconnectBanner(list.pendingReconnect, vm::reconnectNow)

        Panel(Modifier.padding(top = 8.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("ACTIVE", color = Ov.accent, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (active.isEmpty()) "Using the server's DNS" else active.joinToString("   "),
                    color = Ov.text,
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }

        SectionLabel("Resolver")
        Panel {
            ChoiceRow("Off", "Use the DNS the VPN server provides.", prefs.dnsMode == DNS_OFF && !editingCustom) {
                editingCustom = false
                vm.setDnsMode(DNS_OFF)
            }
            for ((key, servers) in ConfigTools.dnsPresets) {
                RowDivider()
                ChoiceRow(
                    key.replaceFirstChar { it.uppercase() },
                    servers.joinToString(" · "),
                    prefs.dnsMode == key && !editingCustom,
                ) {
                    editingCustom = false
                    vm.setDnsMode(key)
                }
            }
            RowDivider()
            ChoiceRow("Custom", "Your own resolver addresses.", editingCustom) { editingCustom = true }
        }

        if (editingCustom) {
            Panel(Modifier.padding(top = 12.dp)) {
                Column(Modifier.padding(16.dp)) {
                    DnsField("Primary DNS", "e.g. 1.1.1.1", primary, primary.isNotBlank() && !primaryOk) { primary = it }
                    Spacer(Modifier.height(10.dp))
                    DnsField("Secondary DNS (optional)", "e.g. 1.0.0.1", secondary, secondary.isNotBlank() && !secondaryOk) { secondary = it }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { vm.applyCustomDns(primary, secondary) },
                        enabled = canSave,
                        colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save and use", style = MaterialTheme.typography.labelLarge)
                    }
                    if (!canSave && (primary.isNotBlank() || secondary.isNotBlank())) {
                        Text(
                            "Enter valid IPv4 or IPv6 addresses.",
                            color = Ov.alert,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }

        Hint(
            "Works for both OpenVPN and WireGuard. For OpenVPN these resolvers replace the ones the server pushes; " +
                "for WireGuard they replace the DNS line in the profile. Applies on the next connection.",
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DnsField(label: String, hint: String, value: String, error: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> !c.isWhitespace() }) },
        singleLine = true,
        isError = error,
        label = { Text(label) },
        placeholder = { Text(hint, color = Ov.faint) },
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Ov.text,
            unfocusedTextColor = Ov.text,
            focusedBorderColor = Ov.accent,
            unfocusedBorderColor = Ov.line,
            focusedLabelColor = Ov.accent,
            unfocusedLabelColor = Ov.dim,
            errorBorderColor = Ov.alert,
            errorLabelColor = Ov.alert,
            cursorColor = Ov.accent,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

// ---- split tunneling ------------------------------------------------------

@Composable
private fun SplitPage(prefs: Prefs, list: ListState, vm: MainViewModel, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val on = prefs.splitMode != SplitMode.OFF

    LaunchedEffect(on) { if (on) vm.loadApps() }

    val apps = remember(list.apps, query, prefs.splitApps) {
        val q = query.trim().lowercase()
        list.apps
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
            .sortedWith(compareByDescending<AppInfo> { it.packageName in prefs.splitApps }.thenBy { it.label.lowercase() })
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
        item { PageHeader("Split tunneling", onBack) }
        item { ReconnectBanner(list.pendingReconnect, vm::reconnectNow) }
        item {
            Panel(Modifier.padding(top = 8.dp)) {
                ChoiceRow("Off", "All apps use the VPN.", prefs.splitMode == SplitMode.OFF) { vm.setSplitMode(SplitMode.OFF) }
                RowDivider()
                ChoiceRow("Bypass VPN", "Selected apps skip the VPN. Everything else is protected.", prefs.splitMode == SplitMode.BYPASS) {
                    vm.setSplitMode(SplitMode.BYPASS)
                }
                RowDivider()
                ChoiceRow("Only selected apps", "Only selected apps use the VPN. Everything else goes direct.", prefs.splitMode == SplitMode.ONLY) {
                    vm.setSplitMode(SplitMode.ONLY)
                }
            }
        }

        if (!on) {
            item {
                Hint("Turn split tunneling on to choose which apps it applies to. Applies on the next connection.")
            }
        } else {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("APPS", color = Ov.accent, style = MaterialTheme.typography.labelMedium)
                        Text(
                            if (prefs.splitApps.isEmpty()) "None selected. Pick at least one app to turn this on." else "${prefs.splitApps.size} selected",
                            color = if (prefs.splitApps.isEmpty()) Ov.amber else Ov.dim,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (prefs.splitApps.isNotEmpty()) {
                        OutlinedButton(
                            onClick = vm::clearSplitApps,
                            border = BorderStroke(1.dp, Ov.line),
                        ) { Text("Clear", color = Ov.dim, style = MaterialTheme.typography.labelLarge) }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search apps", color = Ov.faint) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Ov.dim) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = Ov.dim)
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Ov.text,
                        unfocusedTextColor = Ov.text,
                        focusedContainerColor = Ov.surface,
                        unfocusedContainerColor = Ov.surface,
                        focusedBorderColor = Ov.accent,
                        unfocusedBorderColor = Ov.line,
                        cursorColor = Ov.accent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            if (list.appsLoading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Ov.accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
                }
            } else {
                items(apps, key = { it.packageName }) { app ->
                    AppRow(app, app.packageName in prefs.splitApps) { vm.toggleSplitApp(app.packageName) }
                }
                if (apps.isEmpty()) {
                    item { Hint("No apps match.") }
                }
            }
            item {
                Hint(
                    "Applies on the next connection. Works for both OpenVPN and WireGuard. " +
                        "OneVPN itself is never listed, so server sync keeps working.",
                )
            }
        }
    }
}

@Composable
private fun AppRow(app: AppInfo, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(40.dp))
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, color = Ov.text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app.packageName, color = Ov.faint, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Checkbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(
                checkedColor = Ov.accent,
                checkmarkColor = Ov.onAccent,
                uncheckedColor = Ov.dim,
            ),
        )
    }
}

// ---- appearance -----------------------------------------------------------

@Composable
private fun AppearancePage(prefs: Prefs, vm: MainViewModel, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader("Appearance", onBack)

        SectionLabel("Theme")
        Panel {
            val items = listOf(
                ThemeMode.SYSTEM to "Follows your phone's light or dark setting.",
                ThemeMode.DARK to "Deep navy.",
                ThemeMode.LIGHT to "Bright background.",
                ThemeMode.AMOLED to "Pure black. Saves battery on OLED screens.",
            )
            items.forEachIndexed { i, (mode, desc) ->
                if (i > 0) RowDivider()
                ChoiceRow(mode.label, desc, prefs.theme == mode) { vm.setTheme(mode) }
            }
        }

        SectionLabel("Accent color")
        Panel {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                for (option in accentOptions) {
                    val selected = option.key == prefs.accent
                    val swatch = if (Ov.isDark) option.onDark else option.onLight
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { vm.setAccent(option.key) },
                    ) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .background(swatch, CircleShape)
                                .border(if (selected) 3.dp else 1.dp, if (selected) Ov.text else Ov.line, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF04101C))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            option.label,
                            color = if (selected) Ov.text else Ov.faint,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }

        SectionLabel("Motion")
        Panel {
            SwitchRow(
                title = "Animations",
                subtitle = "Pulsing rings on the connect button and halo effects. Turn off to save battery.",
                checked = prefs.animations,
                onChange = vm::setAnimations,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

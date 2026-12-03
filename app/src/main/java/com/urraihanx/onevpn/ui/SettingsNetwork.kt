package com.urraihanx.onevpn.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VpnKey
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.ConfigTools
import com.urraihanx.onevpn.data.DNS_CUSTOM
import com.urraihanx.onevpn.data.DNS_OFF
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.ProxyType
import com.urraihanx.onevpn.data.SplitMode

// ---- 3. network and routing ------------------------------------------------

@Composable
fun NetworkPage(prefs: Prefs, vm: SettingsViewModel, onPage: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val pending by vm.pendingReconnect.collectAsState()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.sec_network), onBack)
        ReconnectBanner(pending, vm::reconnectNow)

        Panel(Modifier.padding(top = 8.dp)) {
            NavRow(Icons.AutoMirrored.Filled.CallSplit, stringResource(R.string.split_title), splitSummary(prefs)) { onPage(SettingsPage.SPLIT) }
            RowDivider()
            NavRow(Icons.Filled.Dns, stringResource(R.string.dns_title), dnsSummary(prefs)) { onPage(SettingsPage.DNS) }
            RowDivider()
            NavRow(Icons.Filled.VpnKey, stringResource(R.string.proxy_title), proxySummary(prefs)) { onPage(SettingsPage.PROXY) }
        }

        SectionLabel(stringResource(R.string.group_routing))
        Panel {
            SwitchRow(
                stringResource(R.string.allow_lan),
                stringResource(R.string.allow_lan_desc),
                prefs.allowLan,
                onChange = vm::setAllowLan,
            )
            RowDivider()
            ValueRow(
                stringResource(R.string.mtu_title),
                if (prefs.mtu == 0) stringResource(R.string.mtu_auto) else "${prefs.mtu}",
            ) { dialog = "mtu" }
        }
        Hint(stringResource(R.string.routing_hint))
        Spacer(Modifier.height(24.dp))
    }

    if (dialog == "mtu") MtuDialog(prefs.mtu, onSave = vm::setMtu, onDismiss = { dialog = null })
}

@Composable
private fun splitSummary(p: Prefs): String = when {
    p.splitMode == SplitMode.OFF -> stringResource(R.string.off)
    p.splitApps.isEmpty() -> stringResource(R.string.split_pick_apps, splitModeLabel(p.splitMode))
    else -> stringResource(R.string.split_apps_count, splitModeLabel(p.splitMode), p.splitApps.size)
}

@Composable
private fun splitModeLabel(m: SplitMode): String = stringResource(
    when (m) {
        SplitMode.OFF -> R.string.off
        SplitMode.BYPASS -> R.string.split_bypass
        SplitMode.ONLY -> R.string.split_only
    },
)

@Composable
private fun dnsSummary(p: Prefs): String = when (p.dnsMode) {
    DNS_OFF -> stringResource(R.string.dns_summary_off)
    DNS_CUSTOM -> p.dnsServers().joinToString(", ").ifEmpty { stringResource(R.string.dns_custom_unset) }
    else -> p.dnsMode.replaceFirstChar { it.uppercase() } + " · " + ConfigTools.dnsPresets[p.dnsMode].orEmpty().joinToString(", ")
}

@Composable
private fun proxySummary(p: Prefs): String = when {
    p.proxyType == ProxyType.NONE -> stringResource(R.string.proxy_none)
    !p.proxyConfigured() -> stringResource(R.string.proxy_incomplete)
    else -> "${p.proxyType.name} · ${p.proxyHost}:${p.proxyPort}"
}

// ---- custom DNS ------------------------------------------------------------

@Composable
fun DnsPage(prefs: Prefs, vm: SettingsViewModel, onBack: () -> Unit) {
    val pending by vm.pendingReconnect.collectAsState()
    var primary by rememberSaveable { mutableStateOf(prefs.customDns1) }
    var secondary by rememberSaveable { mutableStateOf(prefs.customDns2) }
    var editingCustom by rememberSaveable { mutableStateOf(prefs.dnsMode == DNS_CUSTOM) }

    val primaryOk = ConfigTools.isValidDns(primary)
    val secondaryOk = secondary.isBlank() || ConfigTools.isValidDns(secondary)
    val canSave = primaryOk && secondaryOk
    val active = prefs.effectiveDns()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.dns_title), onBack)
        ReconnectBanner(pending, vm::reconnectNow)

        Panel(Modifier.padding(top = 8.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.dns_active).uppercase(), color = Ov.accent, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (active.isEmpty()) stringResource(R.string.dns_using_server) else active.joinToString("   "),
                    color = Ov.text,
                    style = MaterialTheme.typography.titleSmall,
                )
                if (prefs.dnsServers().isEmpty() && active.isNotEmpty()) {
                    Text(
                        stringResource(if (prefs.threatProtection) R.string.dns_from_threat else R.string.dns_from_leak),
                        color = Ov.faint,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        SectionLabel(stringResource(R.string.dns_resolver))
        Panel {
            ChoiceRow(stringResource(R.string.off), stringResource(R.string.dns_off_desc), prefs.dnsMode == DNS_OFF && !editingCustom) {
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
            ChoiceRow(stringResource(R.string.dns_custom), stringResource(R.string.dns_custom_desc), editingCustom) { editingCustom = true }
        }

        if (editingCustom) {
            Panel(Modifier.padding(top = 12.dp)) {
                Column(Modifier.padding(16.dp)) {
                    DnsField(stringResource(R.string.dns_primary), "1.1.1.1", primary, primary.isNotBlank() && !primaryOk) { primary = it }
                    Spacer(Modifier.height(10.dp))
                    DnsField(stringResource(R.string.dns_secondary), "1.0.0.1", secondary, secondary.isNotBlank() && !secondaryOk) { secondary = it }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { vm.applyCustomDns(primary, secondary) },
                        enabled = canSave,
                        colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.dns_save), style = MaterialTheme.typography.labelLarge) }
                    if (!canSave && (primary.isNotBlank() || secondary.isNotBlank())) {
                        Text(
                            stringResource(R.string.dns_invalid),
                            color = Ov.alert,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }

        Hint(stringResource(R.string.dns_hint))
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
        colors = themedField(),
        modifier = Modifier.fillMaxWidth(),
    )
}

// ---- proxy -----------------------------------------------------------------

@Composable
fun ProxyPage(prefs: Prefs, vm: SettingsViewModel, onBack: () -> Unit) {
    val pending by vm.pendingReconnect.collectAsState()
    var type by rememberSaveable { mutableStateOf(prefs.proxyType) }
    var host by rememberSaveable { mutableStateOf(prefs.proxyHost) }
    var port by rememberSaveable { mutableStateOf(if (prefs.proxyPort > 0) prefs.proxyPort.toString() else "") }
    var user by rememberSaveable { mutableStateOf(prefs.proxyUser) }
    var pass by rememberSaveable { mutableStateOf(prefs.proxyPass) }

    val portNum = port.toIntOrNull()
    val hostOk = ConfigTools.isValidProxyHost(host)
    val portOk = portNum != null && portNum in 1..65535
    val canSave = type == ProxyType.NONE || (hostOk && portOk)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.proxy_title), onBack)
        ReconnectBanner(pending, vm::reconnectNow)

        SectionLabel(stringResource(R.string.proxy_type))
        Panel {
            ChoiceRow(stringResource(R.string.proxy_none), stringResource(R.string.proxy_none_desc), type == ProxyType.NONE) { type = ProxyType.NONE }
            RowDivider()
            ChoiceRow("HTTP", stringResource(R.string.proxy_http_desc), type == ProxyType.HTTP) { type = ProxyType.HTTP }
            RowDivider()
            ChoiceRow("SOCKS5", stringResource(R.string.proxy_socks_desc), type == ProxyType.SOCKS5) { type = ProxyType.SOCKS5 }
        }

        if (type != ProxyType.NONE) {
            Panel(Modifier.padding(top = 12.dp)) {
                Column(Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it.filter { c -> !c.isWhitespace() } },
                        singleLine = true,
                        isError = host.isNotBlank() && !hostOk,
                        label = { Text(stringResource(R.string.proxy_host)) },
                        colors = themedField(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        singleLine = true,
                        isError = port.isNotBlank() && !portOk,
                        label = { Text(stringResource(R.string.proxy_port)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = themedField(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (type == ProxyType.HTTP) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = user,
                            onValueChange = { user = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.proxy_user)) },
                            colors = themedField(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = pass,
                            onValueChange = { pass = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.proxy_pass)) },
                            visualTransformation = PasswordVisualTransformation(),
                            colors = themedField(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        Panel(Modifier.padding(top = 12.dp)) {
            Column(Modifier.padding(16.dp)) {
                Button(
                    onClick = { vm.saveProxy(type, host, portNum ?: 0, user, pass) },
                    enabled = canSave,
                    colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.save), style = MaterialTheme.typography.labelLarge) }
            }
        }
        Hint(stringResource(R.string.proxy_hint))
        Spacer(Modifier.height(24.dp))
    }
}

// ---- split tunneling -------------------------------------------------------

@Composable
fun SplitPage(prefs: Prefs, vm: SettingsViewModel, onBack: () -> Unit) {
    val pending by vm.pendingReconnect.collectAsState()
    val appsState by vm.apps.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    val on = prefs.splitMode != SplitMode.OFF

    LaunchedEffect(on) { if (on) vm.loadApps() }

    val apps = remember(appsState.apps, query, prefs.splitApps, showSystem) {
        val q = query.trim().lowercase()
        appsState.apps
            .filter { showSystem || !it.isSystem || it.packageName in prefs.splitApps }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
            .sortedWith(compareByDescending<AppInfo> { it.packageName in prefs.splitApps }.thenBy { it.label.lowercase() })
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageHeader(stringResource(R.string.split_title), onBack) }
        item { ReconnectBanner(pending, vm::reconnectNow) }
        item {
            Panel(Modifier.padding(top = 8.dp)) {
                ChoiceRow(stringResource(R.string.off), stringResource(R.string.split_off_desc), prefs.splitMode == SplitMode.OFF) { vm.setSplitMode(SplitMode.OFF) }
                RowDivider()
                ChoiceRow(stringResource(R.string.split_bypass), stringResource(R.string.split_bypass_desc), prefs.splitMode == SplitMode.BYPASS) { vm.setSplitMode(SplitMode.BYPASS) }
                RowDivider()
                ChoiceRow(stringResource(R.string.split_only), stringResource(R.string.split_only_desc), prefs.splitMode == SplitMode.ONLY) { vm.setSplitMode(SplitMode.ONLY) }
            }
        }

        if (!on) {
            item { Hint(stringResource(R.string.split_off_hint)) }
        } else {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.split_apps).uppercase(), color = Ov.accent, style = MaterialTheme.typography.labelMedium)
                        Text(
                            if (prefs.splitApps.isEmpty()) stringResource(R.string.split_none_selected)
                            else stringResource(R.string.split_selected, prefs.splitApps.size),
                            color = if (prefs.splitApps.isEmpty()) Ov.amber else Ov.dim,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (prefs.splitApps.isNotEmpty()) {
                        OutlinedButton(onClick = vm::clearSplitApps, border = BorderStroke(1.dp, Ov.line)) {
                            Text(stringResource(R.string.clear), color = Ov.dim, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.split_search), color = Ov.faint) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Ov.dim) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear), tint = Ov.dim)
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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clickable { showSystem = !showSystem }.padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.split_show_system), color = Ov.dim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = showSystem, onCheckedChange = { showSystem = it })
                }
            }
            if (appsState.loading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Ov.accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
                }
            } else {
                items(apps, key = { it.packageName }) { app ->
                    AppRow(app, app.packageName in prefs.splitApps) { vm.toggleSplitApp(app.packageName) }
                }
                if (apps.isEmpty()) item { Hint(stringResource(R.string.split_no_match)) }
            }
            item { Hint(stringResource(R.string.split_hint)) }
        }
    }
}

@Composable
private fun AppRow(app: AppInfo, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 8.dp),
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
            colors = CheckboxDefaults.colors(checkedColor = Ov.accent, checkmarkColor = Ov.onAccent, uncheckedColor = Ov.dim),
        )
    }
}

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

        Panel(Modifier.padding(top = Space.sm)) {
            NavRow(Icons.AutoMirrored.Filled.CallSplit, stringResource(R.string.split_title), splitSummary(prefs)) { onPage(SettingsPage.SPLIT) }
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
        }
        Hint(stringResource(R.string.routing_hint))

        CollapsibleSection(stringResource(R.string.advanced_settings), startExpanded = prefs.mtu != 0) {
            ValueRow(
                stringResource(R.string.mtu_title),
                if (prefs.mtu == 0) stringResource(R.string.mtu_auto) else "${prefs.mtu}",
            ) { dialog = "mtu" }
        }
        Spacer(Modifier.height(Space.xxl))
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
fun dnsSummary(p: Prefs): String = when (p.dnsMode) {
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.dns_title), onBack)
        ReconnectBanner(pending, vm::reconnectNow)

        Panel(Modifier.padding(top = Space.sm)) {
            ChoiceRow(stringResource(R.string.off), null, prefs.dnsMode == DNS_OFF && !editingCustom) {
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
            ChoiceRow(stringResource(R.string.dns_custom), null, editingCustom) { editingCustom = true }
        }

        Reveal(editingCustom) {
            Panel(Modifier.padding(top = Space.md)) {
                Column(Modifier.padding(Space.lg)) {
                    DnsField(stringResource(R.string.dns_primary), "1.1.1.1", primary, primary.isNotBlank() && !primaryOk) { primary = it }
                    Spacer(Modifier.height(Space.sm))
                    DnsField(stringResource(R.string.dns_secondary), "1.0.0.1", secondary, secondary.isNotBlank() && !secondaryOk) { secondary = it }
                    Spacer(Modifier.height(Space.md))
                    Button(
                        onClick = { vm.applyCustomDns(primary, secondary) },
                        enabled = canSave,
                        shape = OvShape.md,
                        colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) { Text(stringResource(R.string.dns_save), style = MaterialTheme.typography.labelLarge) }
                    if (!canSave && (primary.isNotBlank() || secondary.isNotBlank())) {
                        Text(
                            stringResource(R.string.dns_invalid),
                            color = Ov.alert,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = Space.sm),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Space.xxl))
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
        shape = OvShape.md,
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

        Panel(Modifier.padding(top = Space.sm)) {
            ChoiceRow(stringResource(R.string.proxy_none), null, type == ProxyType.NONE) { type = ProxyType.NONE }
            RowDivider()
            ChoiceRow("HTTP", null, type == ProxyType.HTTP) { type = ProxyType.HTTP }
            RowDivider()
            ChoiceRow("SOCKS5", null, type == ProxyType.SOCKS5) { type = ProxyType.SOCKS5 }
        }

        Reveal(type != ProxyType.NONE) {
            Panel(Modifier.padding(top = Space.md)) {
                Column(Modifier.padding(Space.lg)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it.filter { c -> !c.isWhitespace() } },
                        singleLine = true,
                        isError = host.isNotBlank() && !hostOk,
                        label = { Text(stringResource(R.string.proxy_host)) },
                        shape = OvShape.md,
                        colors = themedField(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(Space.sm))
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        singleLine = true,
                        isError = port.isNotBlank() && !portOk,
                        label = { Text(stringResource(R.string.proxy_port)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = OvShape.md,
                        colors = themedField(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (type == ProxyType.HTTP) {
                        Spacer(Modifier.height(Space.sm))
                        OutlinedTextField(
                            value = user,
                            onValueChange = { user = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.proxy_user)) },
                            shape = OvShape.md,
                            colors = themedField(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Space.sm))
                        OutlinedTextField(
                            value = pass,
                            onValueChange = { pass = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.proxy_pass)) },
                            visualTransformation = PasswordVisualTransformation(),
                            shape = OvShape.md,
                            colors = themedField(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        Button(
            onClick = { vm.saveProxy(type, host, portNum ?: 0, user, pass) },
            enabled = canSave,
            shape = OvShape.md,
            colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.lg, vertical = Space.lg)
                .height(48.dp),
        ) { Text(stringResource(R.string.save), style = MaterialTheme.typography.labelLarge) }

        Spacer(Modifier.height(Space.xxl))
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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
        item { PageHeader(stringResource(R.string.split_title), onBack) }
        item { ReconnectBanner(pending, vm::reconnectNow) }
        item {
            Panel(Modifier.padding(top = Space.sm)) {
                ChoiceRow(stringResource(R.string.off), null, prefs.splitMode == SplitMode.OFF) { vm.setSplitMode(SplitMode.OFF) }
                RowDivider()
                ChoiceRow(stringResource(R.string.split_bypass), null, prefs.splitMode == SplitMode.BYPASS) { vm.setSplitMode(SplitMode.BYPASS) }
                RowDivider()
                ChoiceRow(stringResource(R.string.split_only), null, prefs.splitMode == SplitMode.ONLY) { vm.setSplitMode(SplitMode.ONLY) }
            }
        }

        if (on) {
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
                    shape = OvShape.md,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Ov.text,
                        unfocusedTextColor = Ov.text,
                        focusedContainerColor = Ov.surface,
                        unfocusedContainerColor = Ov.surface,
                        focusedBorderColor = Ov.accent,
                        unfocusedBorderColor = Ov.line,
                        cursorColor = Ov.accent,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.lg, top = Space.md),
                )
            }
            item {
                Panel(Modifier.padding(top = Space.sm)) {
                    SwitchRow(stringResource(R.string.split_show_system), null, showSystem, onChange = { showSystem = it })
                }
            }
            if (prefs.splitApps.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.split_selected, prefs.splitApps.size),
                            color = Ov.dim,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(onClick = vm::clearSplitApps, border = BorderStroke(1.dp, Ov.line)) {
                            Text(stringResource(R.string.clear), color = Ov.dim, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            } else {
                item { Spacer(Modifier.height(Space.sm)) }
            }
            if (appsState.loading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(Space.xxxl), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Ov.accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
                }
            } else {
                items(apps, key = { it.packageName }) { app ->
                    AppRow(app, app.packageName in prefs.splitApps) { vm.toggleSplitApp(app.packageName) }
                }
                if (apps.isEmpty()) item { Hint(stringResource(R.string.split_no_match)) }
            }
        }
    }
}

@Composable
private fun AppRow(app: AppInfo, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = Space.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(36.dp))
        Spacer(Modifier.size(Space.md))
        Text(
            app.label,
            color = Ov.text,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Checkbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(checkedColor = Ov.accent, checkmarkColor = Ov.onAccent, uncheckedColor = Ov.dim),
        )
    }
}

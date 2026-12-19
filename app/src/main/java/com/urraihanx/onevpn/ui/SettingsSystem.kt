package com.urraihanx.onevpn.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urraihanx.onevpn.BuildConfig
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.AppLanguage
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.ThemeMode
import com.urraihanx.onevpn.system.AppLock
import com.urraihanx.onevpn.system.DeviceState
import com.urraihanx.onevpn.system.LogExport
import com.urraihanx.onevpn.system.UpdateManager
import com.urraihanx.onevpn.system.UpdateResult
import com.urraihanx.onevpn.system.UpdateDownloadState

@Composable
fun themeLabel(t: ThemeMode): String = stringResource(
    when (t) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.DARK -> R.string.theme_dark
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.AMOLED -> R.string.theme_amoled
    },
)

@Composable
fun languageLabel(l: AppLanguage): String = when (l) {
    AppLanguage.SYSTEM -> stringResource(R.string.lang_system)
    // Each language is always shown in its own script so it can be found from any current language.
    AppLanguage.ENGLISH -> "English"
    AppLanguage.BENGALI -> "বাংলা"
}

// ---- 5. app settings -------------------------------------------------------

@Composable
fun AppPage(prefs: Prefs, vm: SettingsViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val device by vm.device.collectAsState()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }

    // Android 13+: ask once; if it was refused for good, send the user to the system screen.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.refreshDevice()
        if (!granted) ctx.openExternal(DeviceState.appNotificationSettingsIntent(ctx))
    }
    val askNotifications = {
        AppLock.expectReturn()
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else ctx.openExternal(DeviceState.appNotificationSettingsIntent(ctx))
        Unit
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.sec_app), onBack)

        SectionLabel(stringResource(R.string.group_appearance))
        Panel {
            ValueRow(stringResource(R.string.theme_title), themeLabel(prefs.theme)) { dialog = "theme" }
            RowDivider()
            ValueRow(stringResource(R.string.language_title), languageLabel(prefs.language)) { dialog = "language" }
            RowDivider()
            Column(Modifier.padding(horizontal = Space.lg, vertical = Space.md)) {
                Text(stringResource(R.string.accent_title), color = Ov.text, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(Space.md))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (option in accentOptions) {
                        val selected = option.key == prefs.accent
                        val swatch = if (Ov.isDark) option.onDark else option.onLight
                        val ring by animateColorAsState(if (selected) Ov.text else Ov.line, tween(160), label = "ring")
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(OvShape.md)
                                .selectable(selected = selected, role = Role.RadioButton) { vm.setAccent(option.key) }
                                .padding(Space.xs),
                        ) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .background(swatch, CircleShape)
                                    .border(if (selected) 3.dp else 1.dp, ring, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = Ov.onAccent)
                            }
                            Spacer(Modifier.height(Space.xs))
                            Text(option.label, color = if (selected) Ov.text else Ov.faint, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        SectionLabel(stringResource(R.string.group_feedback))
        Panel {
            SwitchRow(stringResource(R.string.haptics), stringResource(R.string.haptics_desc), prefs.haptics, onChange = vm::setHaptics)
            RowDivider()
            SwitchRow(stringResource(R.string.sound), stringResource(R.string.sound_desc), prefs.sound, onChange = vm::setSound)
            RowDivider()
            SwitchRow(stringResource(R.string.animations), stringResource(R.string.animations_desc), prefs.animations, onChange = vm::setAnimations)
        }
        Hint(stringResource(R.string.animations_system_hint))

        SectionLabel(stringResource(R.string.group_notifications))
        Panel {
            SwitchRow(
                stringResource(R.string.live_speed),
                stringResource(R.string.live_speed_desc),
                prefs.liveSpeedNotification,
            ) { on ->
                vm.setLiveSpeed(on)
                if (on && !device.notificationsGranted) askNotifications()
            }
            RowDivider()
            SwitchRow(
                stringResource(R.string.status_alerts),
                stringResource(R.string.status_alerts_desc),
                prefs.statusAlerts,
            ) { on ->
                vm.setStatusAlerts(on)
                if (on && !device.notificationsGranted) askNotifications()
            }
            Reveal(!device.notificationsGranted) {
                Column {
                    RowDivider()
                    ActionRow(
                        stringResource(R.string.perm_notifications),
                        stringResource(R.string.perm_notifications_off),
                        stringResource(R.string.perm_allow),
                        statusColor = Ov.amber,
                    ) { askNotifications() }
                }
            }
        }

        SectionLabel(stringResource(R.string.group_tile))
        Panel {
            val status = when (device.tile) {
                DeviceState.TileStatus.ADDED -> stringResource(R.string.tile_status_added)
                DeviceState.TileStatus.NOT_ADDED -> stringResource(R.string.tile_status_not_added)
                DeviceState.TileStatus.UNKNOWN -> stringResource(
                    if (Build.VERSION.SDK_INT >= 33) R.string.tile_status_unknown else R.string.tile_status_manual,
                )
            }
            ActionRow(
                stringResource(R.string.tile_title),
                status,
                stringResource(R.string.tile_add),
                statusColor = if (device.tile == DeviceState.TileStatus.ADDED) Ov.emerald else Ov.dim,
                enabled = Build.VERSION.SDK_INT >= 33 && device.tile != DeviceState.TileStatus.ADDED,
            ) {
                if (!vm.requestAddTile()) vm.toast(R.string.msg_tile_manual)
            }
        }
        if (Build.VERSION.SDK_INT < 33) Hint(stringResource(R.string.tile_manual_hint))
        Spacer(Modifier.height(Space.xxl))
    }

    when (dialog) {
        "theme" -> ChoiceDialog(
            title = stringResource(R.string.theme_title),
            options = ThemeMode.entries.map { Triple(it, themeLabel(it), stringResource(themeDesc(it))) },
            selected = prefs.theme,
            onSelect = vm::setTheme,
            onDismiss = { dialog = null },
        )
        "language" -> ChoiceDialog(
            title = stringResource(R.string.language_title),
            options = listOf(AppLanguage.SYSTEM, AppLanguage.ENGLISH, AppLanguage.BENGALI).map { Triple(it, languageLabel(it), null) },
            selected = prefs.language,
            onSelect = vm::setLanguage,
            onDismiss = { dialog = null },
        )
    }
}

// ---- 5. data and storage ---------------------------------------------------

@Composable
fun DataPage(prefs: Prefs, vm: SettingsViewModel, onImport: () -> Unit, onCacheCleared: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cacheBytes by vm.cacheBytes.collectAsState()
    val history by vm.history.collectAsState()
    val update by vm.update.collectAsState()
    val updateDownload by vm.updateDownload.collectAsState()
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var cacheDone by remember { mutableStateOf(false) }
    var wasChecking by remember { mutableStateOf(false) }
    var checkDone by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.refreshCacheSize() }
    LaunchedEffect(cacheDone) { if (cacheDone) { delay(1800); cacheDone = false } }
    // Show a check mark for a moment when a manual update check ends with "up to date".
    LaunchedEffect(update) {
        if (update is UpdateResult.Checking) {
            wasChecking = true
        } else if (wasChecking) {
            wasChecking = false
            if (update is UpdateResult.UpToDate) {
                checkDone = true
                delay(1800)
                checkDone = false
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.sec_data), onBack)

        SectionLabel(stringResource(R.string.group_usage))
        Panel {
            StatRow(
                stringResource(R.string.usage_data),
                stringResource(R.string.usage_data_desc, history.size),
                formatBytes(history.sumOf { it.bytesIn + it.bytesOut }),
            )
            RowDivider()
            ActionRow(
                stringResource(R.string.clear_history),
                stringResource(R.string.clear_history_desc),
                stringResource(R.string.clear),
                enabled = history.isNotEmpty(),
            ) { confirm = "history" }
        }

        SectionLabel(stringResource(R.string.group_sync))
        Panel {
            ActionRow(
                stringResource(R.string.clear_cache),
                stringResource(R.string.clear_cache_desc, SettingsViewModel.formatBytes(cacheBytes)),
                stringResource(R.string.clear),
                busy = clearing,
                done = cacheDone,
            ) { confirm = "cache" }
        }

        SectionLabel(stringResource(R.string.group_profiles))
        Panel {
            ActionRow(
                stringResource(R.string.import_config),
                stringResource(R.string.import_config_desc),
                stringResource(R.string.import_action),
                onClick = onImport,
            )
        }

        SectionLabel(stringResource(R.string.group_updates))
        Panel {
            SwitchRow(
                stringResource(R.string.auto_update),
                stringResource(R.string.auto_update_desc),
                prefs.autoUpdateCheck,
                onChange = vm::setAutoUpdateCheck,
            )
            RowDivider()
            ActionRow(
                stringResource(R.string.check_now),
                updateStatus(update, prefs.lastUpdateCheckMillis),
                stringResource(R.string.check_now),
                busy = update is UpdateResult.Checking,
                done = checkDone,
            ) { vm.checkForUpdates() }
            when (val state = updateDownload) {
                UpdateDownloadState.Idle -> {
                    val available = update as? UpdateResult.Available
                    if (available != null) {
                        RowDivider()
                        if (available.sha256 != null) {
                            ActionRow(
                                stringResource(R.string.update_download),
                                stringResource(R.string.update_download_desc),
                                stringResource(R.string.update_download),
                            ) { vm.downloadUpdate(available) }
                        } else {
                            ActionRow(
                                stringResource(R.string.update_release_only),
                                stringResource(R.string.update_checksum_missing),
                                stringResource(R.string.open),
                            ) {
                                ctx.openExternal(
                                    android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(available.pageUrl)),
                                )
                            }
                        }
                    }
                }
                is UpdateDownloadState.Downloading -> {
                    RowDivider()
                    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.md)) {
                        Text(
                            if (state.percent >= 0) stringResource(R.string.update_progress_percent, state.percent)
                            else stringResource(R.string.update_progress_unknown),
                            color = Ov.text,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(Space.sm))
                        if (state.percent >= 0) {
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = state.percent / 100f,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Text(
                            stringResource(R.string.update_progress_size, SettingsViewModel.formatBytes(state.bytes), if (state.total > 0) SettingsViewModel.formatBytes(state.total) else "—"),
                            color = Ov.faint,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                UpdateDownloadState.Verifying -> {
                    RowDivider()
                    ActionRow(stringResource(R.string.update_verifying), stringResource(R.string.update_verifying_desc), stringResource(R.string.update_verifying), busy = true) { }
                }
                is UpdateDownloadState.Ready -> {
                    RowDivider()
                    ActionRow(
                        stringResource(R.string.update_ready),
                        stringResource(R.string.update_ready_desc),
                        stringResource(if (vm.canInstallPackages()) R.string.update_install else R.string.update_allow_install),
                    ) {
                        if (vm.canInstallPackages()) vm.installDownloaded() else vm.openInstallPermissionSettings()
                    }
                }
                is UpdateDownloadState.Failed -> {
                    RowDivider()
                    ActionRow(
                        stringResource(R.string.update_download_failed),
                        state.reason,
                        stringResource(R.string.retry),
                    ) {
                        vm.resetUpdateDownload()
                        (update as? UpdateResult.Available)?.let(vm::downloadUpdate)
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.xxl))
    }

    when (confirm) {
        "cache" -> ConfirmDialog(
            title = stringResource(R.string.clear_cache),
            message = stringResource(R.string.clear_cache_confirm),
            confirmLabel = stringResource(R.string.clear),
            destructive = true,
            onConfirm = {
                clearing = true
                vm.clearCache {
                    onCacheCleared()
                    clearing = false
                    cacheDone = true
                }
            },
            onDismiss = { confirm = null },
        )
        "history" -> ConfirmDialog(
            title = stringResource(R.string.clear_history),
            message = stringResource(R.string.clear_history_confirm),
            confirmLabel = stringResource(R.string.clear),
            destructive = true,
            onConfirm = vm::clearHistory,
            onDismiss = { confirm = null },
        )
    }
}

private fun themeDesc(t: ThemeMode): Int = when (t) {
    ThemeMode.SYSTEM -> R.string.theme_system_desc
    ThemeMode.DARK -> R.string.theme_dark_desc
    ThemeMode.LIGHT -> R.string.theme_light_desc
    ThemeMode.AMOLED -> R.string.theme_amoled_desc
}

@Composable
private fun updateStatus(r: UpdateResult, lastMillis: Long): String = when (r) {
    UpdateResult.Checking -> stringResource(R.string.update_checking)
    UpdateResult.UpToDate -> stringResource(R.string.update_up_to_date, BuildConfig.VERSION_NAME)
    UpdateResult.NoRelease -> stringResource(R.string.update_no_release)
    is UpdateResult.Available -> stringResource(R.string.update_available, r.version)
    is UpdateResult.Failed -> stringResource(R.string.update_failed, r.reason)
    UpdateResult.Idle ->
        if (lastMillis == 0L) stringResource(R.string.update_never)
        else stringResource(R.string.update_last, java.text.DateFormat.getDateTimeInstance().format(java.util.Date(lastMillis)))
}

/** Shown from anywhere when a newer release was found. */
@Composable
fun UpdateDialog(update: UpdateResult.Available, onDismiss: () -> Unit, onDownload: () -> Unit) {
    val ctx = LocalContext.current
    ConfirmDialog(
        title = stringResource(R.string.update_dialog_title, update.version),
        message = stringResource(R.string.update_dialog_body, BuildConfig.VERSION_NAME) +
            if (update.notes.isNotBlank()) "\n\n" + update.notes else "",
        confirmLabel = stringResource(R.string.update_download),
        onConfirm = {
            if (update.sha256 != null) {
                onDownload()
            } else {
                ctx.openExternal(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(update.pageUrl)))
            }
        },
        onDismiss = onDismiss,
    )
}

// ---- 6. about ----------------------------------------------------------------

private const val PROJECT_URL = "https://github.com/UrRaihanX/OneVpn"

@Composable
fun AboutPage(
    prefs: Prefs,
    vm: SettingsViewModel,
    onPage: (SettingsPage) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.sec_about), onBack)

        Panel(Modifier.padding(top = Space.sm)) {
            Row(Modifier.padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Filled.Security, size = 52)
                Spacer(Modifier.size(Space.md))
                Column {
                    Text(stringResource(R.string.app_name), color = Ov.text, style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                        color = Ov.accent,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(stringResource(R.string.about_tagline), color = Ov.faint, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        SectionLabel(stringResource(R.string.group_legal))
        Panel {
            ValueRow(stringResource(R.string.privacy_title), stringResource(R.string.privacy_row)) { dialog = "privacy" }
            RowDivider()
            ValueRow(stringResource(R.string.licenses_title), stringResource(R.string.licenses_row)) { dialog = "licenses" }
        }

        SectionLabel(stringResource(R.string.group_support))
        Panel {
            ValueRow(stringResource(R.string.report_bug), stringResource(R.string.report_bug_desc)) {
                if (!ctx.openExternal(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(bugReportUrl(ctx))))) {
                    vm.toast(R.string.msg_cannot_open_link)
                }
            }
            RowDivider()
            ValueRow(stringResource(R.string.project_title), stringResource(R.string.project_desc)) {
                if (!ctx.openExternal(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(PROJECT_URL)))) {
                    vm.toast(R.string.msg_cannot_open_link)
                }
            }
        }

        CollapsibleSection(stringResource(R.string.group_troubleshooting)) {
            SwitchRow(
                stringResource(R.string.verbose_logging),
                stringResource(R.string.verbose_logging_desc),
                prefs.verboseLogging,
                onChange = vm::setVerboseLogging,
            )
            RowDivider()
            NavRow(Icons.Filled.Description, stringResource(R.string.log_viewer), stringResource(R.string.log_viewer_desc)) {
                onPage(SettingsPage.LOGS)
            }
            RowDivider()
            ActionRow(
                stringResource(R.string.reset_title),
                stringResource(R.string.reset_desc),
                stringResource(R.string.reset_action),
            ) { dialog = "reset" }
        }
        Spacer(Modifier.height(Space.xxl))
    }

    when (dialog) {
        "reset" -> if (prefs.appLockEnabled) {
            // Reset also removes the PIN, so it must not be a way around the lock.
            PinPromptDialog(
                title = stringResource(R.string.reset_title),
                message = stringResource(R.string.reset_pin_body),
                verify = { AppLock.checkPin(it, prefs) },
                onSuccess = vm::resetAll,
                onDismiss = { dialog = null },
            )
        } else {
            ConfirmDialog(
                title = stringResource(R.string.reset_title),
                message = stringResource(R.string.reset_confirm),
                confirmLabel = stringResource(R.string.reset_action),
                destructive = true,
                onConfirm = vm::resetAll,
                onDismiss = { dialog = null },
            )
        }
        "privacy" -> InfoSheet(
            title = stringResource(R.string.privacy_title),
            body = stringResource(R.string.privacy_body),
            onDismiss = { dialog = null },
        )
        "licenses" -> InfoSheet(
            title = stringResource(R.string.licenses_title),
            body = stringResource(R.string.licenses_body),
            onDismiss = { dialog = null },
        )
    }
}

private fun bugReportUrl(ctx: android.content.Context): String {
    val body = """
        **What happened**


        **Steps to reproduce**


        **Environment**
        - OneVPN ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})
        - Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
        - ${Build.MANUFACTURER} ${Build.MODEL}

        Attach the log from Settings > About OneVPN > Troubleshooting > Log viewer if you can.
    """.trimIndent()
    return Uri.parse("https://github.com/UrRaihanX/OneVpn/issues/new").buildUpon()
        .appendQueryParameter("title", "[Bug] ")
        .appendQueryParameter("body", body)
        .build().toString()
}

// ---- log viewer ------------------------------------------------------------

@Composable
fun LogsPage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val version by AppLog.version.collectAsState()
    val lines = remember(version) { AppLog.snapshot() }
    val listState = rememberLazyListState()
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            val ok = LogExport.writeTo(ctx, uri)
            android.widget.Toast.makeText(ctx, if (ok) R.string.msg_log_saved else R.string.msg_log_save_failed, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.log_viewer), onBack)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg, vertical = Space.xs),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = {
                    LogExport.copy(ctx)
                    android.widget.Toast.makeText(ctx, R.string.msg_log_copied, android.widget.Toast.LENGTH_SHORT).show()
                },
                border = BorderStroke(1.dp, Ov.line),
            ) { Text(stringResource(R.string.logs_copy), color = Ov.text) }
            OutlinedButton(
                onClick = { AppLock.expectReturn(); save.launch(LogExport.fileName()) },
                border = BorderStroke(1.dp, Ov.line),
            ) { Text(stringResource(R.string.logs_save), color = Ov.text) }
            OutlinedButton(
                onClick = { AppLock.expectReturn(); ctx.startActivity(LogExport.shareIntent(ctx)) },
                border = BorderStroke(1.dp, Ov.line),
            ) { Text(stringResource(R.string.logs_share), color = Ov.text) }
            OutlinedButton(
                onClick = { confirmClear = true },
                border = BorderStroke(1.dp, Ov.line),
            ) { Text(stringResource(R.string.clear), color = Ov.alert) }
        }
        if (lines.isEmpty()) {
            Hint(stringResource(R.string.logs_empty))
        } else {
            Panel(Modifier.weight(1f).padding(top = Space.xs, bottom = Space.lg)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = Space.md, vertical = Space.sm),
                ) {
                    items(lines.size) { i ->
                        val line = lines[i]
                        Text(
                            line,
                            color = when {
                                " E/" in line -> Ov.alert
                                " D/" in line || " V/" in line -> Ov.faint
                                else -> Ov.dim
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(vertical = 1.dp),
                        )
                    }
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.logs_clear_title),
            message = stringResource(R.string.logs_clear_body),
            confirmLabel = stringResource(R.string.clear),
            destructive = true,
            onConfirm = AppLog::clear,
            onDismiss = { confirmClear = false },
        )
    }
}


// ---- minimal subpages: appearance and updates ------------------------------

@Composable
fun AppearancePage(prefs: Prefs, vm: SettingsViewModel, onBack: () -> Unit) {
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.group_appearance), onBack)

        Panel(Modifier.padding(top = Space.sm)) {
            ValueRow(stringResource(R.string.theme_title), themeLabel(prefs.theme)) { dialog = "theme" }
            RowDivider()
            Column(Modifier.padding(horizontal = Space.lg, vertical = Space.md)) {
                Text(stringResource(R.string.accent_title), color = Ov.text, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(Space.md))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (option in accentOptions) {
                        val selected = option.key == prefs.accent
                        val swatch = if (Ov.isDark) option.onDark else option.onLight
                        val ring by animateColorAsState(if (selected) Ov.text else Ov.line, tween(160), label = "ring")
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(OvShape.md)
                                .selectable(selected = selected, role = Role.RadioButton) { vm.setAccent(option.key) }
                                .padding(Space.xs),
                        ) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .background(swatch, CircleShape)
                                    .border(if (selected) 3.dp else 1.dp, ring, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = Ov.onAccent)
                            }
                            Spacer(Modifier.height(Space.xs))
                            Text(option.label, color = if (selected) Ov.text else Ov.faint, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            RowDivider()
            SwitchRow(stringResource(R.string.animations), null, prefs.animations, onChange = vm::setAnimations)
        }
        Spacer(Modifier.height(Space.xxl))
    }

    if (dialog == "theme") {
        ChoiceDialog(
            title = stringResource(R.string.theme_title),
            options = ThemeMode.entries.map { Triple(it, themeLabel(it), null) },
            selected = prefs.theme,
            onSelect = vm::setTheme,
            onDismiss = { dialog = null },
        )
    }
}

@Composable
fun UpdatesPage(prefs: Prefs, vm: SettingsViewModel, onBack: () -> Unit) {
    val update by vm.update.collectAsState()
    val download by vm.updateDownload.collectAsState()
    val checking = update is UpdateResult.Checking

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.set_check_updates), onBack)

        Panel(Modifier.padding(top = Space.sm)) {
            Column(Modifier.padding(Space.lg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Filled.Security, size = 48)
                    Spacer(Modifier.size(Space.md))
                    Column {
                        Text(stringResource(R.string.app_name), color = Ov.text, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                            color = Ov.accent,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Spacer(Modifier.height(Space.md))
                Text(
                    updateStatus(update, prefs.lastUpdateCheckMillis),
                    color = Ov.dim,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(Space.lg))
                Button(
                    onClick = {
                        val available = update as? UpdateResult.Available
                        if (available != null && download == UpdateDownloadState.Idle) {
                            vm.downloadUpdate(available)
                        } else {
                            vm.checkForUpdates()
                        }
                    },
                    enabled = !checking,
                    shape = OvShape.md,
                    colors = ButtonDefaults.buttonColors(containerColor = Ov.accent, contentColor = Ov.onAccent),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    if (checking) {
                        CircularProgressIndicator(
                            color = Ov.onAccent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Text(
                            stringResource(
                                if (update is UpdateResult.Available && download == UpdateDownloadState.Idle) R.string.update_download
                                else R.string.check_now,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            when (val state = download) {
                UpdateDownloadState.Idle -> Unit
                is UpdateDownloadState.Downloading -> {
                    RowDivider()
                    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.md)) {
                        Text(
                            if (state.percent >= 0) stringResource(R.string.update_progress_percent, state.percent)
                            else stringResource(R.string.update_progress_unknown),
                            color = Ov.text,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(Space.sm))
                        if (state.percent >= 0) {
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = state.percent / 100f,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Text(
                            stringResource(
                                R.string.update_progress_size,
                                SettingsViewModel.formatBytes(state.bytes),
                                if (state.total > 0) SettingsViewModel.formatBytes(state.total) else "—",
                            ),
                            color = Ov.faint,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                UpdateDownloadState.Verifying -> {
                    RowDivider()
                    ActionRow(
                        stringResource(R.string.update_verifying),
                        stringResource(R.string.update_verifying_desc),
                        stringResource(R.string.update_verifying),
                        busy = true,
                    ) { }
                }
                is UpdateDownloadState.Ready -> {
                    RowDivider()
                    ActionRow(
                        stringResource(R.string.update_ready),
                        stringResource(R.string.update_ready_desc),
                        stringResource(if (vm.canInstallPackages()) R.string.update_install else R.string.update_allow_install),
                    ) {
                        if (vm.canInstallPackages()) vm.installDownloaded() else vm.openInstallPermissionSettings()
                    }
                }
                is UpdateDownloadState.Failed -> {
                    RowDivider()
                    ActionRow(
                        stringResource(R.string.update_download_failed),
                        state.reason,
                        stringResource(R.string.retry),
                    ) {
                        vm.resetUpdateDownload()
                        (update as? UpdateResult.Available)?.let(vm::downloadUpdate)
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.xxl))
    }
}

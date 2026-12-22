package com.urraihanx.onevpn.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import android.os.Build
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.urraihanx.onevpn.BuildConfig
import com.urraihanx.onevpn.R
import com.urraihanx.onevpn.data.AppLanguage
import com.urraihanx.onevpn.data.AppLog
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.ThemeMode
import com.urraihanx.onevpn.system.LogExport
import com.urraihanx.onevpn.system.UpdateDownloadState
import com.urraihanx.onevpn.system.UpdateResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val inApp = update.canDownloadInApp
    ConfirmDialog(
        title = stringResource(R.string.update_dialog_title, update.version),
        message = stringResource(
            if (inApp) R.string.update_dialog_body else R.string.update_dialog_body_browser,
            BuildConfig.VERSION_NAME,
        ) + if (update.notes.isNotBlank()) "\n\n" + update.notes else "",
        confirmLabel = stringResource(if (inApp) R.string.update_download else R.string.update_open_release),
        onConfirm = {
            if (inApp) {
                onDownload()
            } else {
                ctx.openExternal(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(update.pageUrl)))
            }
        },
        onDismiss = onDismiss,
    )
}

// ---- log viewer ------------------------------------------------------------

@Composable
fun LogsPage(prefs: Prefs, vm: SettingsViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by AppLog.version.collectAsStateWithLifecycle()
    val lines = remember(version) { AppLog.snapshot() }
    val listState = rememberLazyListState()
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { LogExport.writeTo(ctx, uri) }
                android.widget.Toast.makeText(
                    ctx,
                    if (ok) R.string.msg_log_saved else R.string.msg_log_save_failed,
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.log_viewer), onBack)
        Panel(Modifier.padding(bottom = Space.sm)) {
            SwitchRow(
                stringResource(R.string.verbose_logging),
                stringResource(R.string.verbose_logging_desc),
                prefs.verboseLogging,
                onChange = vm::setVerboseLogging,
            )
        }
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
                onClick = { save.launch(LogExport.fileName()) },
                border = BorderStroke(1.dp, Ov.line),
            ) { Text(stringResource(R.string.logs_save), color = Ov.text) }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val intent = runCatching { withContext(Dispatchers.IO) { LogExport.shareIntent(ctx) } }.getOrNull()
                        if (intent != null) {
                            ctx.openExternal(intent)
                        } else {
                            android.widget.Toast.makeText(ctx, R.string.msg_log_save_failed, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                },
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                RowDivider()
                SwitchRow(
                    stringResource(R.string.dynamic_color),
                    stringResource(R.string.dynamic_color_sub),
                    prefs.dynamicColor,
                    onChange = vm::setDynamicColor,
                )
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
    val ctx = LocalContext.current
    val update by vm.update.collectAsStateWithLifecycle()
    val download by vm.updateDownload.collectAsStateWithLifecycle()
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
                            if (available.canDownloadInApp) {
                                vm.downloadUpdate(available)
                            } else {
                                ctx.openExternal(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(available.pageUrl)))
                            }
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
                        val available = update as? UpdateResult.Available
                        Text(
                            stringResource(
                                when {
                                    available != null && download == UpdateDownloadState.Idle && available.canDownloadInApp -> R.string.update_download
                                    available != null && download == UpdateDownloadState.Idle -> R.string.update_open_release
                                    else -> R.string.check_now
                                },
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
                                progress = { state.percent / 100f },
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
                        val available = update as? UpdateResult.Available
                        if (available != null) {
                            if (available.canDownloadInApp) {
                                vm.downloadUpdate(available)
                            } else {
                                ctx.openExternal(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(available.pageUrl)))
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.xxl))
    }
}

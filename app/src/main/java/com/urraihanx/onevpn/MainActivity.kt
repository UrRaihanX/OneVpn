package com.urraihanx.onevpn

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import com.urraihanx.onevpn.system.Feedback
import com.urraihanx.onevpn.system.UpdateResult
import com.urraihanx.onevpn.ui.AppRoot
import com.urraihanx.onevpn.ui.LocalHaptic
import com.urraihanx.onevpn.ui.MainViewModel
import com.urraihanx.onevpn.ui.Onboarding
import com.urraihanx.onevpn.ui.OneVpnTheme
import com.urraihanx.onevpn.ui.SettingsViewModel
import com.urraihanx.onevpn.ui.SplashOverlay
import com.urraihanx.onevpn.ui.UpdateDialog
import com.urraihanx.onevpn.ui.isDarkTheme
import com.urraihanx.onevpn.ui.paletteFor
import com.urraihanx.onevpn.ui.paletteWithDynamic
import com.urraihanx.onevpn.vpn.Stage

class MainActivity : AppCompatActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Cold start only; a language change recreates the Activity with a saved state and must not reconnect.
        if (savedInstanceState == null) {
            if (intent?.action == ACTION_QUICK_CONNECT) {
                viewModel.controller.connectPreferred(reason = "app shortcut")
            } else {
                viewModel.onAppLaunched()
            }
        }
        setContent {
            val prefs by viewModel.prefs.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val dark = isDarkTheme(prefs.theme, systemDark)
            val palette = paletteWithDynamic(paletteFor(prefs.theme, prefs.accent, systemDark), prefs.dynamicColor, this)

            // Status and navigation bar icons follow the chosen theme, not the phone's.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                )
                onDispose { }
            }

            val view = LocalView.current
            // Decided once per launch, so the intro cannot vanish mid-way when settings change under it.
            var showIntro by rememberSaveable { mutableStateOf(!prefs.onboardingDone) }
            var splashDone by rememberSaveable { mutableStateOf(false) }
            OneVpnTheme(palette, prefs.animations) {
                CompositionLocalProvider(LocalHaptic provides { Feedback.tap(view, prefs.haptics) }) {
                    Box(Modifier.fillMaxSize()) {
                        if (showIntro) {
                            Onboarding(onDone = {
                                viewModel.finishOnboarding()
                                showIntro = false
                            })
                        } else {
                            Host(viewModel)
                        }
                        if (!splashDone) SplashOverlay(onFinished = { splashDone = true })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_QUICK_CONNECT) {
            viewModel.controller.connectPreferred(reason = "app shortcut")
        }
    }

    override fun onStart() {
        super.onStart()
        (application as OneVpnApp).controller.appInForeground = true
    }

    override fun onStop() {
        (application as OneVpnApp).controller.appInForeground = false
        super.onStop()
    }

    @Composable
    private fun Host(vm: MainViewModel) {
        val controller = vm.controller

        val vpnPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result: ActivityResult ->
            controller.onPermissionResult(result.resultCode == RESULT_OK)
        }
        val notificationPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { settingsViewModel.refreshDevice() }

        // Ask for POST_NOTIFICATIONS once, on Android 13+.
        var asked by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!asked && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                asked = true
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        LaunchedEffect(controller) {
            controller.permissionRequests.collect {
                vpnPermission.launch(it)
            }
        }

        val vpn by controller.state.collectAsStateWithLifecycle()
        val list by vm.list.collectAsStateWithLifecycle()
        val prefs by vm.prefs.collectAsStateWithLifecycle()

        // Haptic and sound on connect and disconnect.
        val view = LocalView.current
        val stage = vpn.stage
        var previous by remember { mutableStateOf(stage) }
        LaunchedEffect(stage) {
            val p = viewModel.prefs.value
            if (stage == Stage.CONNECTED && previous != Stage.CONNECTED) {
                Feedback.heavy(view, p.haptics)
                Feedback.tone(true, p.sound)
            } else if (stage == Stage.IDLE && previous != Stage.IDLE && previous != Stage.PREPARING) {
                Feedback.reject(view, p.haptics)
                Feedback.tone(false, p.sound)
            }
            previous = stage
        }

        val update by settingsViewModel.update.collectAsStateWithLifecycle()
        val updateDialogVisible by settingsViewModel.updateDialogVisible.collectAsStateWithLifecycle()
        if (updateDialogVisible) {
            (update as? UpdateResult.Available)?.let { available ->
                UpdateDialog(available, settingsViewModel::dismissUpdate) { settingsViewModel.downloadUpdate(available) }
            }
        }

        val importPicker = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument(),
        ) { uri -> if (uri != null) vm.importFrom(uri) }
        AppRoot(
            vpn = vpn,
            list = list,
            prefs = prefs,
            vm = vm,
            sv = settingsViewModel,
            onImport = { importPicker.launch(arrayOf("*/*")) },
        )
    }

    companion object {
        const val ACTION_QUICK_CONNECT = "com.urraihanx.onevpn.action.QUICK_CONNECT"
    }
}

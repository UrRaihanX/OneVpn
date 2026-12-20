package com.urraihanx.onevpn

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.activity.result.ActivityResult
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalView
import com.urraihanx.onevpn.system.AppLock
import com.urraihanx.onevpn.system.Feedback
import com.urraihanx.onevpn.system.UpdateResult
import com.urraihanx.onevpn.ui.LocalHaptic
import com.urraihanx.onevpn.ui.LockScreen
import com.urraihanx.onevpn.ui.Onboarding
import com.urraihanx.onevpn.ui.SplashOverlay
import com.urraihanx.onevpn.ui.MainViewModel
import com.urraihanx.onevpn.ui.SettingsViewModel
import com.urraihanx.onevpn.ui.UpdateDialog
import com.urraihanx.onevpn.vpn.Stage
import com.urraihanx.onevpn.ui.AppRoot
import com.urraihanx.onevpn.ui.OneVpnTheme
import com.urraihanx.onevpn.ui.isDarkTheme
import com.urraihanx.onevpn.ui.paletteFor

class MainActivity : AppCompatActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as OneVpnApp
        AppLock.init(app, app.settings.current.appLockEnabled)
        // Cold start only; a language change recreates the Activity with a saved state and must not reconnect.
        if (savedInstanceState == null) viewModel.onAppLaunched()
        setContent {
            val prefs by viewModel.prefs.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val dark = isDarkTheme(prefs.theme, systemDark)
            val palette = paletteFor(prefs.theme, prefs.accent, systemDark)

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

            val locked by AppLock.locked.collectAsState()
            val view = LocalView.current
            // Decided once per launch, so the intro cannot vanish mid-way when settings change under it.
            var showIntro by rememberSaveable { mutableStateOf(!prefs.onboardingDone) }
            var splashDone by rememberSaveable { mutableStateOf(false) }
            OneVpnTheme(palette, prefs.animations) {
                CompositionLocalProvider(LocalHaptic provides { Feedback.tap(view, prefs.haptics) }) {
                    Box(Modifier.fillMaxSize()) {
                        when {
                            locked && prefs.appLockEnabled -> LockScreen(prefs)
                            showIntro -> Onboarding(onDone = {
                                viewModel.finishOnboarding()
                                showIntro = false
                            })
                            else -> Host(viewModel)
                        }
                        if (!splashDone) SplashOverlay(onFinished = { splashDone = true })
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppLock.onActivityStarted()
        (application as OneVpnApp).controller.appInForeground = true
    }

    override fun onResume() {
        super.onResume()
        if ((application as OneVpnApp).settings.current.appLockEnabled) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
        AppLock.onActivityResumed()
    }

    override fun onStop() {
        (application as OneVpnApp).controller.appInForeground = false
        AppLock.onActivityStopped((application as OneVpnApp).settings.current.appLockEnabled)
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
                AppLock.expectReturn()
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        LaunchedEffect(controller) {
            controller.permissionRequests.collect {
                AppLock.expectReturn()
                vpnPermission.launch(it)
            }
        }

        // Haptic and sound on connect and disconnect.
        val view = LocalView.current
        val stage = controller.state.collectAsState().value.stage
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

        val update by settingsViewModel.update.collectAsState()
        val updateDialogVisible by settingsViewModel.updateDialogVisible.collectAsState()
        if (updateDialogVisible) {
            (update as? UpdateResult.Available)?.let { available ->
                UpdateDialog(available, settingsViewModel::dismissUpdate) { settingsViewModel.downloadUpdate(available) }
            }
        }

        val importPicker = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument(),
        ) { uri -> if (uri != null) vm.importFrom(uri) }

        val vpn by controller.state.collectAsState()
        val list by vm.list.collectAsState()
        val prefs by vm.prefs.collectAsState()
        val history by vm.history.collectAsState()
        AppRoot(
            vpn = vpn,
            list = list,
            prefs = prefs,
            history = history,
            vm = vm,
            sv = settingsViewModel,
            onImport = {
                AppLock.expectReturn()
                importPicker.launch(arrayOf("*/*"))
            },
        )
    }
}

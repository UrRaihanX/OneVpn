package com.urraihanx.onevpn

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.activity.result.ActivityResult
import com.urraihanx.onevpn.ui.MainViewModel
import com.urraihanx.onevpn.ui.AppRoot
import com.urraihanx.onevpn.ui.OneVpnTheme
import com.urraihanx.onevpn.ui.isDarkTheme
import com.urraihanx.onevpn.ui.paletteFor

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

            OneVpnTheme(palette, prefs.animations) {
                Host(viewModel)
            }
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
        ) { /* The tunnel works either way; only the notification is affected. */ }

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
            controller.permissionRequests.collect { vpnPermission.launch(it) }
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
            onImport = { importPicker.launch(arrayOf("*/*")) },
        )
    }
}

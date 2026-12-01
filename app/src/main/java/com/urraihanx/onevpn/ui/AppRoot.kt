package com.urraihanx.onevpn.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.urraihanx.onevpn.vpn.VpnUiState

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    SERVERS("Servers", Icons.Filled.Place),
    SETTINGS("Settings", Icons.Filled.Settings),
}

@Composable
fun AppRoot(
    vpn: VpnUiState,
    list: ListState,
    vm: MainViewModel,
    onImport: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(list.message) {
        val msg = list.message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.consumeMessage()
    }

    Scaffold(
        containerColor = Ov.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = Ov.surface) {
                Tab.entries.forEachIndexed { index, t ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label, style = androidx.compose.material3.MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Ov.cyan,
                            selectedTextColor = Ov.cyan,
                            indicatorColor = Ov.cyan.copy(alpha = 0.16f),
                            unselectedIconColor = Ov.faint,
                            unselectedTextColor = Ov.faint,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        AnimatedContent(
            targetState = tab,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) },
            label = "tabs",
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { current ->
            when (Tab.entries[current]) {
                Tab.HOME -> HomeScreen(vpn, list, vm, onOpenServers = { tab = Tab.SERVERS.ordinal })
                Tab.SERVERS -> ServersScreen(vpn, list, vm, onConnected = { tab = Tab.HOME.ordinal })
                Tab.SETTINGS -> SettingsScreen(list, vm, onImport)
            }
        }
    }
}

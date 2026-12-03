package com.urraihanx.onevpn.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import com.urraihanx.onevpn.R
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.urraihanx.onevpn.data.Prefs
import com.urraihanx.onevpn.data.SessionRecord
import com.urraihanx.onevpn.vpn.VpnUiState

private enum class Tab(@StringRes val label: Int, val icon: ImageVector) {
    HOME(R.string.tab_home, Icons.Filled.Home),
    LOCATIONS(R.string.tab_locations, Icons.Filled.Place),
    ACTIVITY(R.string.tab_activity, Icons.Filled.Timeline),
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings),
}

@Composable
fun AppRoot(
    vpn: VpnUiState,
    list: ListState,
    prefs: Prefs,
    history: List<SessionRecord>,
    vm: MainViewModel,
    sv: SettingsViewModel,
    onImport: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var settingsPage by rememberSaveable { mutableStateOf(SettingsPage.HUB) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(list.message) {
        val msg = list.message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.consumeMessage()
    }

    LaunchedEffect(sv) { sv.messages.collect { snackbar.showSnackbar(it) } }

    // Back steps out of a settings sub page, then out of any non-home tab.
    BackHandler(enabled = tab == Tab.SETTINGS.ordinal && settingsPage != SettingsPage.HUB) {
        settingsPage = settingsPage.back()
    }
    BackHandler(enabled = tab != Tab.HOME.ordinal && !(tab == Tab.SETTINGS.ordinal && settingsPage != SettingsPage.HUB)) {
        tab = Tab.HOME.ordinal
    }

    Scaffold(
        containerColor = Ov.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = Ov.surface) {
                Tab.entries.forEachIndexed { index, t ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = {
                            if (index == Tab.SETTINGS.ordinal && tab == index) settingsPage = SettingsPage.HUB
                            tab = index
                        },
                        icon = { Icon(t.icon, contentDescription = stringResource(t.label)) },
                        label = { Text(stringResource(t.label), style = MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Ov.accent,
                            selectedTextColor = Ov.accent,
                            indicatorColor = Ov.accent.copy(alpha = 0.16f),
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
                Tab.HOME -> HomeScreen(vpn, list, prefs, vm, onOpenServers = { tab = Tab.LOCATIONS.ordinal })
                Tab.LOCATIONS -> LocationsScreen(vpn, list, prefs, vm, onConnected = { tab = Tab.HOME.ordinal })
                Tab.ACTIVITY -> ActivityScreen(vpn, history, vm)
                Tab.SETTINGS -> SettingsScreen(
                    page = settingsPage,
                    onPage = { settingsPage = it },
                    prefs = prefs,
                    vm = sv,
                    onImport = onImport,
                    onCacheCleared = vm::onCacheCleared,
                )
            }
        }
    }
}

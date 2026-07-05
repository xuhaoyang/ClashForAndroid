package com.github.kr328.clash.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.github.kr328.clash.R
import com.github.kr328.clash.ui.screens.DashboardScreen
import com.github.kr328.clash.ui.screens.LogsScreen
import com.github.kr328.clash.ui.screens.ProfilesScreen
import com.github.kr328.clash.ui.screens.ProxiesScreen
import com.github.kr328.clash.ui.screens.SettingsScreen
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold

sealed class BottomNavItem(
    val route: String,
    val icon: ImageVector,
    val labelResId: Int
) {
    data object Dashboard : BottomNavItem("dashboard", Icons.Default.Dashboard, R.string.dashboard)
    data object Proxies : BottomNavItem("proxies", Icons.Default.SwapHoriz, R.string.clash_proxy_manage)
    data object Profiles : BottomNavItem("profiles", Icons.Default.Folder, R.string.clash_profiles)
    data object Logs : BottomNavItem("logs", Icons.AutoMirrored.Filled.Notes, R.string.clash_logs)
    data object Settings : BottomNavItem("settings", Icons.Default.Settings, R.string.clash_settings)
}

@Composable
fun MainScreen(vpnPermissionLauncher: ActivityResultLauncher<android.content.Intent>) {
    var selectedItem by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val isSniEnabled = remember {
        context.getSharedPreferences("sni_bypass", android.content.Context.MODE_PRIVATE)
            .getBoolean("sni_enabled", false)
    }

    val items = if (isSniEnabled) {
        listOf(
            NavigationItem(
                label = stringResource(id = BottomNavItem.Dashboard.labelResId),
                icon = BottomNavItem.Dashboard.icon
            ),
            NavigationItem(
                label = stringResource(id = BottomNavItem.Logs.labelResId),
                icon = BottomNavItem.Logs.icon
            ),
            NavigationItem(
                label = stringResource(id = BottomNavItem.Settings.labelResId),
                icon = BottomNavItem.Settings.icon
            )
        )
    } else {
        listOf(
            NavigationItem(
                label = stringResource(id = BottomNavItem.Dashboard.labelResId),
                icon = BottomNavItem.Dashboard.icon
            ),
            NavigationItem(
                label = stringResource(id = BottomNavItem.Proxies.labelResId),
                icon = BottomNavItem.Proxies.icon
            ),
            NavigationItem(
                label = stringResource(id = BottomNavItem.Profiles.labelResId),
                icon = BottomNavItem.Profiles.icon
            ),
            NavigationItem(
                label = stringResource(id = BottomNavItem.Logs.labelResId),
                icon = BottomNavItem.Logs.icon
            ),
            NavigationItem(
                label = stringResource(id = BottomNavItem.Settings.labelResId),
                icon = BottomNavItem.Settings.icon
            )
        )
    }

    Scaffold(
        bottomBar = {
            NavigationBar(
                items = items,
                selected = selectedItem,
                onClick = { selectedItem = it }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = paddingValues.calculateBottomPadding())
        ) {
            if (isSniEnabled) {
                when (selectedItem) {
                    0 -> DashboardScreen(vpnPermissionLauncher)
                    1 -> LogsScreen()
                    2 -> SettingsScreen()
                }
            } else {
                when (selectedItem) {
                    0 -> DashboardScreen(vpnPermissionLauncher)
                    1 -> ProxiesScreen()
                    2 -> ProfilesScreen()
                    3 -> LogsScreen()
                    4 -> SettingsScreen()
                }
            }
        }
    }
}

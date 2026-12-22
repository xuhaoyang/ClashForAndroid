package com.github.kr328.clash.ui.components

import androidx.activity.result.ActivityResultLauncher
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.R
import com.github.kr328.clash.ui.screens.DashboardScreen
import com.github.kr328.clash.ui.screens.LogsScreen
import com.github.kr328.clash.ui.screens.ProfilesScreen
import com.github.kr328.clash.ui.screens.ProxiesScreen
import com.github.kr328.clash.ui.screens.SettingsScreen
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class ShellDestination(
    val icon: VariableSymbol,
    val labelResId: Int,
)

@Composable
fun MainScreen(vpnPermissionLauncher: ActivityResultLauncher<android.content.Intent>) {
    var selectedItem by rememberSaveable { mutableIntStateOf(0) }
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.background)

    val destinations = remember {
        listOf(
            ShellDestination(MiuixIcons.Symbol.HomeScreen, R.string.dashboard),
            ShellDestination(MiuixIcons.Symbol.GlobalVpn, R.string.clash_proxy_manage),
            ShellDestination(MiuixIcons.Symbol.Folder, R.string.clash_profiles),
            ShellDestination(MiuixIcons.Symbol.Notes, R.string.clash_logs),
            ShellDestination(MiuixIcons.Symbol.Settings, R.string.clash_settings),
        )
    }
    val navigationItems = destinations.map { destination ->
        val icon = remember(destination.icon) {
            destination.icon.toImageVector(weight = SymbolWeights.Medium)
        }
        GlassNavigationItem(
            icon = icon,
            label = stringResource(destination.labelResId),
            contentDescription = stringResource(destination.labelResId),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.background),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                GlassNavigationBar(
                    items = navigationItems,
                    selectedIndex = selectedItem,
                    onSelect = { selectedItem = it },
                    backdrop = backdrop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                )
            },
        ) { innerPadding ->
            val bottomInset = innerPadding.calculateBottomPadding()
            when (selectedItem) {
                0 -> DashboardScreen(
                    vpnPermissionLauncher = vpnPermissionLauncher,
                    backdrop = backdrop,
                    bottomInset = bottomInset,
                    onProfileClick = { selectedItem = 2 },
                )
                1 -> ProxiesScreen(backdrop = backdrop, bottomInset = bottomInset)
                2 -> ProfilesScreen(backdrop = backdrop, bottomInset = bottomInset)
                3 -> LogsScreen(backdrop = backdrop, bottomInset = bottomInset)
                else -> SettingsScreen(backdrop = backdrop, bottomInset = bottomInset)
            }
        }
    }
}

package com.github.kr328.clash.ui.screens

import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.ui.theme.ThemeController
import com.github.kr328.clash.viewmodel.SettingsViewModel
import com.github.kr328.clash.ui.screens.AccessControlScreen
import com.github.kr328.clash.ui.screens.CustomHostsScreen
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TopAppBar

data class SettingsItem(
    val title: String,
    val subtitle: String? = null,
    val icon: ImageVector,
    val type: SettingsType,
    val key: String = "",
    val onClick: () -> Unit = {}
)

enum class SettingsType {
    NAVIGATE, SWITCH, INFO
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(paddingValues: androidx.compose.foundation.layout.PaddingValues) {
    val viewModel: SettingsViewModel = viewModel()
    val context = LocalContext.current
    val isDarkMode = ThemeController.isDarkMode
    var showAccessControl by remember { mutableStateOf(false) }
    val scrollBehavior = MiuixScrollBehavior()

    LaunchedEffect(Unit) {
        viewModel.loadSettings()
        AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.getEmptyLocaleList())
    }

    

    var showCustomHosts by remember { mutableStateOf(false) }

    val versionName = remember { getAppVersionName(context) }

    val proxySettings = listOf(
        SettingsItem(
            title = stringResource(id = R.string.proxy_setting_vpn_setting_bypass_private_network),
            subtitle = stringResource(id = R.string.proxy_setting_vpn_setting_bypass_private_network_summary),
            icon = Icons.Default.Wifi,
            type = SettingsType.SWITCH,
            key = "bypass_private"
        ),
        SettingsItem(
            title = stringResource(id = R.string.proxy_setting_vpn_setting_ipv6),
            subtitle = stringResource(id = R.string.proxy_setting_vpn_setting_ipv6_summary),
            icon = Icons.Default.NetworkCheck,
            type = SettingsType.SWITCH,
            key = "ipv6"
        ),
        SettingsItem(
            title = stringResource(id = R.string.proxy_setting_vpn_setting_access_control),
            subtitle = stringResource(id = R.string.proxy_setting_vpn_setting_access_control_summary),
            icon = Icons.Default.Apps,
            type = SettingsType.NAVIGATE,
            onClick = { showAccessControl = true }
        ),
        SettingsItem(
            title = stringResource(id = R.string.custom_hosts_title),
            subtitle = stringResource(id = R.string.custom_hosts_summary),
            icon = Icons.Default.Edit,
            type = SettingsType.NAVIGATE,
            onClick = { showCustomHosts = true }
        ),
    )

    val appearanceSettings = listOf(
        SettingsItem(
            title = stringResource(id = R.string.dark_mode),
            icon = Icons.Default.Palette,
            type = SettingsType.SWITCH,
            key = "dark_mode"
        ),
    )

    var showAboutScreen by remember { mutableStateOf(false) }
    var showOpenSourceScreen by remember { mutableStateOf(false) }

    val aboutSettings = listOf(
        SettingsItem(
            title = stringResource(id = R.string.about),
            subtitle = "v$versionName",
            icon = Icons.Default.Security,
            type = SettingsType.NAVIGATE,
            onClick = { showAboutScreen = true }
        ),
    )

    val switchStates = mapOf(
        "dark_mode" to isDarkMode,
        "ipv6" to viewModel.ipv6Enabled,
        "bypass_private" to viewModel.bypassPrivateNetwork
    )

    val showSubScreen = showAboutScreen || showOpenSourceScreen || showCustomHosts || showAccessControl

    BackHandler(enabled = showSubScreen) {
        when {
            showOpenSourceScreen -> {
                showOpenSourceScreen = false
                showAboutScreen = true
            }
            showAboutScreen -> showAboutScreen = false
            showCustomHosts -> showCustomHosts = false
            showAccessControl -> showAccessControl = false
        }
    }

    Scaffold(
        modifier = Modifier.padding(bottom = paddingValues.calculateBottomPadding()),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (!showSubScreen) {
                TopAppBar(
                    title = stringResource(id = R.string.clash_settings),
                    largeTitle = stringResource(id = R.string.clash_settings),
                    scrollBehavior = scrollBehavior
                )
            }
        }
    ) { innerPadding ->
        if (showAboutScreen) {
                AboutScreen(
                    onBack = { showAboutScreen = false },
                    onOpenSourceClick = { showAboutScreen = false; showOpenSourceScreen = true }
                )
            } else if (showOpenSourceScreen) {
            OpenSourceScreen(
                onBack = { showOpenSourceScreen = false; showAboutScreen = true }
            )
        } else if (showCustomHosts) {
            CustomHostsScreen(
                onBack = { showCustomHosts = false }
            )
        } else if (showAccessControl) {
            AccessControlScreen(
                onBack = { showAccessControl = false }
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    bottom = 32.dp
                )
            ) {
                item {
                    SettingsGroup(
                        title = stringResource(id = R.string.application_setting_proxy),
                        items = proxySettings,
                        switchStates = switchStates,
                        onSwitchChange = { key, value ->
                            when (key) {
                                "ipv6" -> viewModel.updateIPv6Enabled(value)
                                "bypass_private" -> viewModel.updateBypassPrivateNetwork(value)
                            }
                        },
                        onItemClick = { item -> item.onClick() }
                    )
                }

                item {
                    SettingsGroup(
                        title = stringResource(id = R.string.appearance_settings),
                        items = appearanceSettings,
                        switchStates = switchStates,
                        onSwitchChange = { key, value ->
                            when (key) {
                                "dark_mode" -> ThemeController.updateDarkMode(value)
                            }
                        },
                        onItemClick = { item -> item.onClick() }
                    )
                }

                item {
                    SettingsGroup(
                        title = stringResource(id = R.string.about),
                        items = aboutSettings,
                        switchStates = emptyMap(),
                        onSwitchChange = { _, _ -> },
                        onItemClick = { item -> item.onClick() }
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
fun SettingsGroup(
    title: String,
    items: List<SettingsItem>,
    switchStates: Map<String, Boolean>,
    onSwitchChange: (String, Boolean) -> Unit,
    onItemClick: (SettingsItem) -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SmallTitle(
            text = title
        )
        Card(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                items.forEach { item ->
                    SettingsItemRow(
                        item = item,
                        isChecked = switchStates[item.key] ?: false,
                        onCheckedChange = { onSwitchChange(item.key, it) },
                        onClick = { onItemClick(item) }
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsItemRow(
    item: SettingsItem,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit = {},
    isSelected: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.primary.copy(alpha = 0.1f)
                else Color.Transparent
            )
            .clickable(enabled = item.type == SettingsType.NAVIGATE) { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (item.subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        when (item.type) {
            SettingsType.NAVIGATE -> {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SettingsType.SWITCH -> {
                Switch(
                    checked = isChecked,
                    onCheckedChange = onCheckedChange
                )
            }
            SettingsType.INFO -> {}
        }
    }
}

private fun getAppVersionName(context: android.content.Context): String {
    return try {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        packageInfo?.versionName ?: "1.0.0"
    } catch (e: Exception) {
        "1.0.0"
    }
}
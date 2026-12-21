package com.github.kr328.clash.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.MainApplication
import com.github.kr328.clash.R
import com.github.kr328.clash.ui.components.GlassPage
import com.github.kr328.clash.ui.theme.AppThemeMode
import com.github.kr328.clash.ui.theme.ThemeController
import com.github.kr328.clash.viewmodel.SettingsViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun appVersionName(context: android.content.Context): String {
    return try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
    } catch (_: Exception) {
        "1.0.0"
    }
}

@Composable
fun SettingsScreen(
    backdrop: LayerBackdrop,
    bottomInset: Dp,
) {
    val viewModel: SettingsViewModel = viewModel()
    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.setContext(context)
        viewModel.startObserving()
    }
    LaunchedEffect(viewModel.errorMessage) {
        viewModel.errorMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
    }

    var showAccessControl by remember { mutableStateOf(false) }
    var showCustomHosts by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showOpenSource by remember { mutableStateOf(false) }

    BackHandler(enabled = showAbout || showOpenSource || showCustomHosts || showAccessControl) {
        when {
            showOpenSource -> {
                showOpenSource = false
                showAbout = true
            }
            showAbout -> showAbout = false
            showCustomHosts -> showCustomHosts = false
            showAccessControl -> showAccessControl = false
        }
    }

    when {
        showAbout -> AboutScreen(
            backdrop = backdrop,
            bottomInset = bottomInset,
            onBack = { showAbout = false },
            onOpenSourceClick = {
                showAbout = false
                showOpenSource = true
            },
        )
        showOpenSource -> OpenSourceScreen(
            backdrop = backdrop,
            bottomInset = bottomInset,
            onBack = {
                showOpenSource = false
                showAbout = true
            },
        )
        showCustomHosts -> CustomHostsScreen(
            backdrop = backdrop,
            bottomInset = bottomInset,
            onBack = { showCustomHosts = false },
        )
        showAccessControl -> AccessControlScreen(
            backdrop = backdrop,
            bottomInset = bottomInset,
            onBack = { showAccessControl = false },
        )
        else -> SettingsHome(
            viewModel = viewModel,
            backdrop = backdrop,
            bottomInset = bottomInset,
            onAccessControl = { showAccessControl = true },
            onCustomHosts = { showCustomHosts = true },
            onAbout = { showAbout = true },
            onOpenSource = {
                showAbout = false
                showOpenSource = true
            },
        )
    }
}

@Composable
private fun SettingsHome(
    viewModel: SettingsViewModel,
    backdrop: LayerBackdrop,
    bottomInset: Dp,
    onAccessControl: () -> Unit,
    onCustomHosts: () -> Unit,
    onAbout: () -> Unit,
    onOpenSource: () -> Unit,
) {
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    var showProxyModeDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    val versionName = remember { appVersionName(context) }
    val localeTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val languageLabel = when {
        localeTags.startsWith("zh") -> stringResource(R.string.language_chinese)
        localeTags.startsWith("en") -> stringResource(R.string.language_english)
        else -> stringResource(R.string.language_system)
    }
    val themeLabel = when (ThemeController.mode) {
        AppThemeMode.SYSTEM -> stringResource(R.string.theme_system)
        AppThemeMode.LIGHT -> stringResource(R.string.theme_light)
        AppThemeMode.DARK -> stringResource(R.string.theme_dark)
    }
    val proxyModeLabel = if (viewModel.proxyMode == MainApplication.PROXY_MODE_VPN) {
        stringResource(R.string.proxy_setting_vpn_mode)
    } else {
        stringResource(R.string.proxy_setting_proxy_mode)
    }

    GlassPage(
        title = stringResource(id = R.string.clash_settings),
        largeTitle = stringResource(id = R.string.clash_settings),
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(
                start = 12.dp,
                top = 6.dp,
                end = 12.dp,
                bottom = bottomInset + 30.dp,
            ),
        ) {
            item {
                SmallTitle(
                    text = stringResource(R.string.application_setting_proxy),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    SettingsRow(
                        icon = Icons.Default.SwapHoriz,
                        title = stringResource(R.string.proxy_mode_title),
                        subtitle = proxyModeLabel,
                        onClick = { showProxyModeDialog = true },
                    )
                    SettingsSwitchRow(
                        icon = Icons.Default.Power,
                        title = stringResource(R.string.application_setting_start_on_boot),
                        subtitle = stringResource(R.string.application_setting_start_on_boot_summary),
                        checked = viewModel.startOnBoot,
                        onCheckedChange = viewModel::updateStartOnBoot,
                    )
                    SettingsSwitchRow(
                        icon = Icons.Default.NetworkCheck,
                        title = stringResource(R.string.proxy_setting_vpn_setting_ipv6),
                        subtitle = stringResource(R.string.proxy_setting_vpn_setting_ipv6_summary),
                        checked = viewModel.ipv6Enabled,
                        onCheckedChange = viewModel::updateIPv6Enabled,
                    )
                    SettingsSwitchRow(
                        icon = Icons.Default.Wifi,
                        title = stringResource(R.string.proxy_setting_vpn_setting_bypass_private_network),
                        subtitle = stringResource(R.string.proxy_setting_vpn_setting_bypass_private_network_summary),
                        checked = viewModel.bypassPrivateNetwork,
                        onCheckedChange = viewModel::updateBypassPrivateNetwork,
                    )
                    SettingsRow(
                        icon = Icons.Default.Apps,
                        title = stringResource(R.string.proxy_setting_vpn_setting_access_control),
                        subtitle = stringResource(R.string.proxy_setting_vpn_setting_access_control_summary),
                        onClick = onAccessControl,
                    )
                    SettingsRow(
                        icon = Icons.Default.Edit,
                        title = stringResource(R.string.custom_hosts_title),
                        subtitle = stringResource(R.string.custom_hosts_summary),
                        onClick = onCustomHosts,
                    )
                }
                Text(
                    text = stringResource(R.string.vpn_settings_apply_hint),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            item {
                SmallTitle(
                    text = stringResource(R.string.appearance_settings),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    SettingsRow(
                        icon = Icons.Default.Palette,
                        title = stringResource(R.string.theme_title),
                        subtitle = themeLabel,
                        onClick = { showThemeDialog = true },
                    )
                    SettingsRow(
                        icon = Icons.Default.Language,
                        title = stringResource(R.string.language),
                        subtitle = languageLabel,
                        onClick = { showLanguageDialog = true },
                    )
                }
            }

            item {
                SmallTitle(
                    text = stringResource(R.string.about),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    SettingsRow(
                        icon = Icons.Default.Info,
                        title = "Clash Ultra",
                        subtitle = "v$versionName",
                        onClick = onAbout,
                    )
                    SettingsRow(
                        icon = Icons.Default.Security,
                        title = stringResource(R.string.open_source_licenses_title),
                        subtitle = stringResource(R.string.open_source_licenses_summary),
                        onClick = onOpenSource,
                    )
                }
            }
        }
    }

    OverlayDialog(
        show = showProxyModeDialog,
        title = stringResource(R.string.proxy_mode_title),
        onDismissRequest = { showProxyModeDialog = false },
    ) {
        ChoiceRow(
            text = stringResource(R.string.proxy_setting_vpn_mode),
            summary = stringResource(R.string.proxy_setting_vpn_mode_summary),
            selected = viewModel.proxyMode == MainApplication.PROXY_MODE_VPN,
            onClick = {
                viewModel.updateProxyMode(MainApplication.PROXY_MODE_VPN)
                showProxyModeDialog = false
            },
        )
        ChoiceRow(
            text = stringResource(R.string.proxy_setting_proxy_mode),
            summary = stringResource(R.string.proxy_setting_proxy_mode_summary),
            selected = viewModel.proxyMode == MainApplication.PROXY_MODE_PROXY_ONLY,
            onClick = {
                viewModel.updateProxyMode(MainApplication.PROXY_MODE_PROXY_ONLY)
                showProxyModeDialog = false
            },
        )
        Spacer(modifier = Modifier.height(10.dp))
        TextButton(
            text = stringResource(R.string.cancel),
            onClick = { showProxyModeDialog = false },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    OverlayDialog(
        show = showThemeDialog,
        title = stringResource(R.string.theme_title),
        onDismissRequest = { showThemeDialog = false },
    ) {
        AppThemeMode.entries.forEach { mode ->
            ChoiceRow(
                text = when (mode) {
                    AppThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                    AppThemeMode.LIGHT -> stringResource(R.string.theme_light)
                    AppThemeMode.DARK -> stringResource(R.string.theme_dark)
                },
                selected = ThemeController.mode == mode,
                onClick = {
                    ThemeController.setMode(context, mode)
                    showThemeDialog = false
                },
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        TextButton(
            text = stringResource(R.string.cancel),
            onClick = { showThemeDialog = false },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    OverlayDialog(
        show = showLanguageDialog,
        title = stringResource(R.string.language),
        onDismissRequest = { showLanguageDialog = false },
    ) {
        ChoiceRow(
            text = stringResource(R.string.language_system),
            selected = localeTags.isEmpty(),
            onClick = {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
                showLanguageDialog = false
            },
        )
        ChoiceRow(
            text = stringResource(R.string.language_chinese),
            selected = localeTags.startsWith("zh"),
            onClick = {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("zh-CN"))
                showLanguageDialog = false
            },
        )
        ChoiceRow(
            text = stringResource(R.string.language_english),
            selected = localeTags.startsWith("en"),
            onClick = {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
                showLanguageDialog = false
            },
        )
        Spacer(modifier = Modifier.height(10.dp))
        TextButton(
            text = stringResource(R.string.cancel),
            onClick = { showLanguageDialog = false },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: (() -> Unit)? = null,
    trailIcon: ImageVector = Icons.Default.ChevronRight,
    hiddenTrail: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.primary,
            modifier = Modifier.width(24.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = title,
                color = MiuixTheme.colorScheme.onSurfaceContainer,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (!hiddenTrail) {
            Icon(
                imageVector = trailIcon,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.primary,
            modifier = Modifier.width(24.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = title,
                color = MiuixTheme.colorScheme.onSurfaceContainer,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun ChoiceRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    summary: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.padding(start = 10.dp)) {
            Text(
                text = text,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

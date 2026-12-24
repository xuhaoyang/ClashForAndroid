package com.github.kr328.clash.ui.screens

import androidx.activity.result.ActivityResultLauncher
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.ui.components.GlassActionButton
import com.github.kr328.clash.ui.components.GlassIconAction
import com.github.kr328.clash.ui.components.GlassPage
import com.github.kr328.clash.ui.components.SymbolIcon
import com.github.kr328.clash.viewmodel.DashboardViewModel
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ConnectionSpeed
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    if (bytes < 1024 * 1024) return "%.1f KB".format(bytes / 1024.0)
    if (bytes < 1024 * 1024 * 1024) return "%.1f MB".format(bytes / (1024.0 * 1024))
    return "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))
}

fun formatSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond < 1024) return "$bytesPerSecond B/s"
    if (bytesPerSecond < 1024 * 1024) return "%.1f KB/s".format(bytesPerSecond / 1024.0)
    return "%.1f MB/s".format(bytesPerSecond / (1024.0 * 1024))
}

fun formatRunningTime(milliseconds: Long): String {
    val seconds = (milliseconds / 1000).coerceAtLeast(0).toInt()
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format("%02d:%02d", minutes, secs)
    }
}

@Composable
fun DashboardScreen(
    vpnPermissionLauncher: ActivityResultLauncher<android.content.Intent>,
    backdrop: LayerBackdrop,
    bottomInset: Dp,
    onProfileClick: () -> Unit = {},
) {
    val viewModel: DashboardViewModel = viewModel()
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    var showForceRestartDialog by remember { mutableStateOf(false) }
    var showProxyPicker by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.setContext(context)
        viewModel.startObserving()
        viewModel.syncServiceState()
    }

    LaunchedEffect(viewModel.pendingVpnPermission) {
        viewModel.pendingVpnPermission?.let { intent ->
            vpnPermissionLauncher.launch(intent)
            viewModel.consumePendingVpnPermission()
        }
    }

    GlassPage(
        title = "Clash Ultra",
        largeTitle = "Clash Ultra",
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        actions = {
            if (viewModel.isVpnRunning) {
                GlassIconAction(
                    onClick = { showForceRestartDialog = true },
                    icon = MiuixIcons.Symbol.Refresh,
                    contentDescription = stringResource(R.string.force_restart_core),
                )
            }
        },
        floatingActionButtonBottomPadding = bottomInset,
        floatingActionButton = {
            GlassActionButton(
                text = if (viewModel.isVpnRunning) {
                    stringResource(R.string.stop_proxy)
                } else {
                    stringResource(R.string.clash_status_click_to_start)
                },
                onClick = {
                    if (viewModel.isVpnRunning) {
                        viewModel.stopProxy()
                    } else {
                        viewModel.startProxy(context)?.let { vpnPermissionLauncher.launch(it) }
                    }
                },
                backdrop = backdrop,
                modifier = Modifier
                    .fillMaxWidth(),
                icon = if (viewModel.isVpnRunning) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = innerPadding.calculateTopPadding() + 12.dp,
                end = 16.dp,
                bottom = bottomInset + 116.dp,
            ),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        StatusCard(
                            isRunning = viewModel.isVpnRunning,
                            isInitFailed = viewModel.isInitFailed,
                            errorMessage = viewModel.errorMessage,
                            downloadTotal = viewModel.downloadTotal,
                            uploadTotal = viewModel.uploadTotal,
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        TrafficCard(
                            downloadSpeed = viewModel.downloadSpeed,
                            uploadSpeed = viewModel.uploadSpeed,
                            downloadTotal = viewModel.downloadTotal,
                            uploadTotal = viewModel.uploadTotal,
                        )
                    }
                }
            }

            item {
                Column {
                    SmallTitle(
                        text = stringResource(R.string.proxy_mode_title),
                        insideMargin = PaddingValues(start = 8.dp, top = 4.dp, bottom = 6.dp),
                    )
                    ModeCard(
                        mode = viewModel.currentMode,
                        proxyGroup = viewModel.modeProxyGroup,
                        proxyName = viewModel.modeProxyName,
                        proxyOptions = viewModel.modeProxyOptions,
                        onModeChange = viewModel::setMode,
                        onPickProxy = { showProxyPicker = true },
                    )
                }
            }

            item {
                ProfileSummaryCard(
                    profileName = viewModel.activeProfileName,
                    proxyName = if (viewModel.currentMode == "Direct") "" else viewModel.modeProxyName,
                    onClick = onProfileClick,
                )
            }

            item {
                NetworkCard(
                    ipAddress = viewModel.ipAddress,
                    country = viewModel.country,
                )
            }
        }
    }

    OverlayDialog(
        show = showForceRestartDialog,
        title = stringResource(R.string.force_restart_core),
        summary = stringResource(R.string.force_restart_confirm),
        onDismissRequest = { showForceRestartDialog = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = stringResource(R.string.cancel),
                onClick = { showForceRestartDialog = false },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.restart),
                onClick = {
                    showForceRestartDialog = false
                    viewModel.forceRestartCore(context) { intent -> vpnPermissionLauncher.launch(intent) }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    OverlayDialog(
        show = showProxyPicker,
        title = stringResource(R.string.mode_proxy_select_title),
        summary = viewModel.modeProxyGroup,
        onDismissRequest = { showProxyPicker = false },
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(viewModel.modeProxyOptions) { option ->
                    BasicComponent(
                        title = option,
                        onClick = {
                            showProxyPicker = false
                            viewModel.setModeProxy(viewModel.modeProxyGroup, option)
                        },
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun StatusCard(
    isRunning: Boolean,
    isInitFailed: Boolean = false,
    errorMessage: String = "",
    downloadTotal: Long,
    uploadTotal: Long,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        colors = if (isRunning) {
            CardDefaults.defaultColors(color = Color(0xFFDFFAE4))
        } else {
            CardDefaults.defaultColors(color = Color(0xFFFFE0E0))
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (isRunning) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset(38.dp, 45.dp),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    MiuixIcon(
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        modifier = Modifier.size(170.dp),
                        tint = Color(0xFF36D167),
                        contentDescription = null,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset(38.dp, 45.dp),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    MiuixIcon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        modifier = Modifier.size(170.dp),
                        tint = Color(0xFFE53935),
                        contentDescription = null,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(all = 16.dp),
            ) {
                MiuixText(
                    modifier = Modifier.fillMaxWidth(),
                    text = when {
                        isInitFailed -> stringResource(R.string.dashboard_init_failed)
                        isRunning -> stringResource(id = R.string.clash_status_started)
                        else -> stringResource(id = R.string.clash_status_stopped)
                    },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (isInitFailed && errorMessage.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    MiuixText(
                        modifier = Modifier.fillMaxWidth(),
                        text = errorMessage,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 3,
                    )
                } else if (isRunning) {
                    Spacer(modifier = Modifier.height(2.dp))
                    MiuixText(
                        modifier = Modifier.fillMaxWidth(),
                        text = stringResource(id = R.string.clash_status_forwarded_traffic)
                            .format(formatBytes(downloadTotal + uploadTotal)),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
fun TrafficCard(
    downloadSpeed: Long,
    uploadSpeed: Long,
    downloadTotal: Long,
    uploadTotal: Long,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SymbolIcon(
                    symbol = MiuixIcons.Symbol.ConnectionSpeed,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                MiuixText(
                    text = stringResource(id = R.string.traffic_stats),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MiuixText(
                        text = "↓ ${formatSpeed(downloadSpeed)}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    MiuixText(
                        text = "${stringResource(id = R.string.download)}: ${formatBytes(downloadTotal)}",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MiuixText(
                        text = "↑ ${formatSpeed(uploadSpeed)}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primaryVariant,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    MiuixText(
                        text = "${stringResource(id = R.string.upload)}: ${formatBytes(uploadTotal)}",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeCard(
    mode: String,
    proxyGroup: String,
    proxyName: String,
    proxyOptions: List<String>,
    onModeChange: (String) -> Unit,
    onPickProxy: () -> Unit,
) {
    val modes = listOf("Rule", "Global", "Direct")
    val tabs = listOf(
        stringResource(R.string.clash_proxy_manage_summary_rule),
        stringResource(R.string.clash_proxy_manage_summary_global),
        stringResource(R.string.clash_proxy_manage_summary_direct),
    )
    Column {
        TabRow(
            tabs = tabs,
            selectedTabIndex = modes.indexOf(mode).coerceAtLeast(0),
            onTabSelected = { onModeChange(modes[it]) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                if (mode == "Direct") {
                    MiuixText(
                        text = stringResource(R.string.mode_proxy_direct_hint),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                } else {
                    InfoLine(
                        label = stringResource(R.string.mode_proxy_group),
                        value = proxyGroup.ifBlank { "---" },
                    )
                    BasicComponent(
                        title = stringResource(R.string.mode_proxy_current),
                        summary = proxyName.ifBlank { "---" },
                        onClick = onPickProxy.takeIf { proxyOptions.isNotEmpty() },
                        insideMargin = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileSummaryCard(
    profileName: String,
    proxyName: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
    ) {
        val activeLabel = stringResource(R.string.active_configuration)
        ArrowPreference(
            title = profileName.ifBlank { stringResource(R.string.clash_profiles_summary_unselected) },
            summary = if (proxyName.isNotBlank()) "$activeLabel · $proxyName" else activeLabel,
            onClick = onClick,
        )
    }
}

@Composable
private fun NetworkCard(ipAddress: String, country: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
        ) {
            MiuixText(
                text = stringResource(R.string.network_info),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
            )
            Spacer(modifier = Modifier.height(10.dp))
            InfoLine(
                label = stringResource(R.string.ip_address),
                value = ipAddress,
            )
            Spacer(modifier = Modifier.height(8.dp))
            InfoLine(
                label = stringResource(R.string.country),
                value = country,
            )
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        MiuixText(
            text = label,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 14.sp,
        )
        MiuixText(
            text = value,
            color = MiuixTheme.colorScheme.onSurfaceContainer,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

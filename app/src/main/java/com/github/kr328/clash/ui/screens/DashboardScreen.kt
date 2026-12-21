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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.github.kr328.clash.viewmodel.DashboardViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.overlay.OverlayDialog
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

    LaunchedEffect(viewModel) {
        viewModel.setContext(context)
        viewModel.startObserving()
        viewModel.syncServiceState()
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
                    icon = Icons.Default.RestartAlt,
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
                icon = if (viewModel.isVpnRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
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
                        onModeChange = viewModel::setMode,
                    )
                }
            }

            item {
                ProfileSummaryCard(
                    profileName = viewModel.activeProfileName,
                    proxyName = viewModel.currentProxyName,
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
                    Icon(
                        modifier = Modifier.size(170.dp),
                        imageVector = Icons.Rounded.CheckCircleOutline,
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
                    Icon(
                        modifier = Modifier.size(170.dp),
                        imageVector = Icons.Rounded.ErrorOutline,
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
                Text(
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
                    Text(
                        modifier = Modifier.fillMaxWidth(),
                        text = errorMessage,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 3,
                    )
                } else if (isRunning) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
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
                Icon(
                    imageVector = Icons.Default.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(id = R.string.traffic_stats),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "↓ ${formatSpeed(downloadSpeed)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${stringResource(id = R.string.download)}: ${formatBytes(downloadTotal)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "↑ ${formatSpeed(uploadSpeed)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${stringResource(id = R.string.upload)}: ${formatBytes(uploadTotal)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeCard(
    mode: String,
    onModeChange: (String) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ModeTab(
                text = stringResource(R.string.clash_proxy_manage_summary_rule),
                selected = mode == "Rule",
                onClick = { onModeChange("Rule") },
                modifier = Modifier.weight(1f),
            )
            ModeTab(
                text = stringResource(R.string.clash_proxy_manage_summary_global),
                selected = mode == "Global",
                onClick = { onModeChange("Global") },
                modifier = Modifier.weight(1f),
            )
            ModeTab(
                text = stringResource(R.string.clash_proxy_manage_summary_direct),
                selected = mode == "Direct",
                onClick = { onModeChange("Direct") },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ModeTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = if (selected) MiuixTheme.colorScheme.primary else Color.Transparent
    val content = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = content,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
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
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.active_configuration),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = profileName.ifBlank { stringResource(R.string.clash_profiles_summary_unselected) },
                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                if (proxyName.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = proxyName,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        maxLines = 1,
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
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
            Text(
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
        Text(
            text = label,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 14.sp,
        )
        Text(
            text = value,
            color = MiuixTheme.colorScheme.onSurfaceContainer,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

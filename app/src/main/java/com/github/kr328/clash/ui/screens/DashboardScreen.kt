package com.github.kr328.clash.ui.screens

import androidx.activity.result.ActivityResultLauncher
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.viewmodel.DashboardViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar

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
    val seconds = (milliseconds / 1000).toInt()
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    if (hours > 0) {
        return String.format("%d:%02d:%02d", hours, minutes, secs)
    }
    return String.format("%02d:%02d", minutes, secs)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    vpnPermissionLauncher: ActivityResultLauncher<android.content.Intent>,
    paddingValues: androidx.compose.foundation.layout.PaddingValues,
    onProfileClick: () -> Unit = {}
) {
    val viewModel: DashboardViewModel = viewModel()
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    var showForceRestartDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.setContext(context)
        viewModel.startObserving()
        viewModel.syncServiceState()
    }

    Scaffold(
        modifier = Modifier.padding(bottom = paddingValues.calculateBottomPadding()),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = "Clash Ultra",
                largeTitle = "Clash Ultra",
                scrollBehavior = scrollBehavior,
                actions = {
                    IconButton(
                        onClick = { showForceRestartDialog = true },
                        enabled = viewModel.isVpnRunning && !viewModel.isSniMode
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = stringResource(id = R.string.force_restart_core)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                    onClick = {
                        if (viewModel.isVpnRunning) {
                            viewModel.stopProxy()
                        } else {
                            val intent = viewModel.startProxy(context)
                            intent?.let { vpnPermissionLauncher.launch(it) }
                        }
                    },
                    containerColor = if (viewModel.isVpnRunning)
                        MaterialTheme.colorScheme.primaryContainer
                    else
                        MaterialTheme.colorScheme.primary,
                    contentColor = if (viewModel.isVpnRunning)
                        MaterialTheme.colorScheme.onPrimaryContainer
                    else
                        MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(
                        imageVector = if (viewModel.isVpnRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (viewModel.isVpnRunning)
                            formatRunningTime(viewModel.runningTime)
                        else
                            stringResource(id = R.string.clash_status_click_to_start),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 100.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        StatusCard(
                            isRunning = viewModel.isVpnRunning,
                            isInitFailed = viewModel.isInitFailed,
                            errorMessage = viewModel.errorMessage,
                            downloadTotal = viewModel.downloadTotal,
                            uploadTotal = viewModel.uploadTotal,
                            isSniMode = viewModel.isSniMode
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        TrafficCard(
                            downloadSpeed = viewModel.downloadSpeed,
                            uploadSpeed = viewModel.uploadSpeed,
                            downloadTotal = viewModel.downloadTotal,
                            uploadTotal = viewModel.uploadTotal
                        )
                    }
                }
            }

            item {
                ModeCard(
                    mode = if (viewModel.isSniMode) "Direct" else viewModel.currentMode,
                    onModeChange = { if (!viewModel.isSniMode) viewModel.setMode(it) },
                    isSniMode = viewModel.isSniMode
                )
            }

            if (!viewModel.isSniMode) {
                item {
                ProfileCard(
                    profileName = viewModel.activeProfileName,
                    proxyName = viewModel.currentProxyName,
                    onClick = onProfileClick
                )
            }
            }

            item {
                NetworkCard(
                    ipAddress = viewModel.ipAddress,
                    country = viewModel.country
                )
            }

            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }

    if (showForceRestartDialog) {
        AlertDialog(
            onDismissRequest = { showForceRestartDialog = false },
            title = { Text(stringResource(id = R.string.force_restart_core)) },
            text = { Text(stringResource(id = R.string.force_restart_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.forceRestartCore(context)
                        showForceRestartDialog = false
                    }
                ) {
                    Text(stringResource(id = android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showForceRestartDialog = false }) {
                    Text(stringResource(id = android.R.string.cancel))
                }
            }
        )
    }
}

@Composable
fun StatusCard(
    isRunning: Boolean,
    isInitFailed: Boolean = false,
    errorMessage: String = "",
    downloadTotal: Long,
    uploadTotal: Long,
    isSniMode: Boolean = false
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        colors = if (isRunning) {
            CardDefaults.defaultColors(
                color = if (isSniMode) Color(0xFFE0E7FF) else Color(0xFFDFFAE4)
            )
        } else {
            CardDefaults.defaultColors(
                color = Color(0xFFFFE0E0)
            )
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (isRunning) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset(38.dp, 45.dp),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Icon(
                        modifier = Modifier.size(170.dp),
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        tint = if (isSniMode) Color(0xFF6366F1) else Color(0xFF36D167),
                        contentDescription = null
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset(38.dp, 45.dp),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Icon(
                        modifier = Modifier.size(170.dp),
                        imageVector = Icons.Rounded.ErrorOutline,
                        tint = Color(0xFFE53935),
                        contentDescription = null
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(all = 16.dp)
            ) {
                Text(
                    modifier = Modifier.fillMaxWidth(),
                    text = when {
                        isInitFailed -> "初始化失败"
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
                        maxLines = 3
                    )
                } else if (isRunning) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        modifier = Modifier.fillMaxWidth(),
                        text = if (isSniMode)
                            stringResource(id = R.string.sni_bypass_running)
                        else
                            stringResource(id = R.string.clash_status_forwarded_traffic).format(formatBytes(downloadTotal + uploadTotal)),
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
    uploadTotal: Long
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(id = R.string.traffic_stats),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "↓ ${formatSpeed(downloadSpeed)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${stringResource(id = R.string.download)}: ${formatBytes(downloadTotal)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "↑ ${formatSpeed(uploadSpeed)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${stringResource(id = R.string.upload)}: ${formatBytes(uploadTotal)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun ModeCard(mode: String, onModeChange: (String) -> Unit, isSniMode: Boolean = false) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(id = R.string.clash_proxy_manage),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                ModeTab(
                    text = stringResource(id = R.string.clash_proxy_manage_summary_rule),
                    selected = mode == "Rule",
                    onClick = { onModeChange("Rule") },
                    enabled = !isSniMode
                )
                ModeTab(
                    text = stringResource(id = R.string.clash_proxy_manage_summary_global),
                    selected = mode == "Global",
                    onClick = { onModeChange("Global") },
                    enabled = !isSniMode
                )
                ModeTab(
                    text = stringResource(id = R.string.clash_proxy_manage_summary_direct),
                    selected = mode == "Direct",
                    onClick = { onModeChange("Direct") },
                    enabled = !isSniMode
                )
            }
        }
    }
}

@Composable
fun ModeTab(text: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    androidx.compose.material3.Surface(
        modifier = Modifier
            .padding(4.dp)
            .clickable(enabled = enabled) { onClick() },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        color = if (selected)
            MaterialTheme.colorScheme.primary
        else
            MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected)
                MaterialTheme.colorScheme.onPrimary
            else if (enabled)
                MaterialTheme.colorScheme.onSurfaceVariant
            else
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun ProfileCard(profileName: String, proxyName: String, onClick: () -> Unit = {}) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(id = R.string.clash_profiles),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (profileName.isNotEmpty()) {
                        if (proxyName.isNotEmpty()) {
                            "已激活 $profileName - $proxyName"
                        } else {
                            stringResource(id = R.string.clash_profiles_summary_selected).format(profileName)
                        }
                    } else {
                        stringResource(id = R.string.clash_profiles_summary_unselected)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun NetworkCard(ipAddress: String, country: String) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = stringResource(id = R.string.network_info),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(id = R.string.ip_address),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = ipAddress,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(id = R.string.country),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = country,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
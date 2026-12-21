package com.github.kr328.clash.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.ui.components.GlassIconAction
import com.github.kr328.clash.ui.components.GlassPage
import com.github.kr328.clash.ui.theme.warningColor
import com.github.kr328.clash.viewmodel.LogEntry
import com.github.kr328.clash.viewmodel.LogsViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class LogLevelDisplay {
    INFO, WARNING, ERROR, DEBUG
}

fun mapLogLevel(level: String): LogLevelDisplay {
    return when (level.uppercase()) {
        "WARN", "WARNING" -> LogLevelDisplay.WARNING
        "ERROR" -> LogLevelDisplay.ERROR
        "DEBUG" -> LogLevelDisplay.DEBUG
        else -> LogLevelDisplay.INFO
    }
}

@Composable
fun LogsScreen(
    backdrop: LayerBackdrop,
    bottomInset: Dp,
) {
    val viewModel: LogsViewModel = viewModel()
    val scrollBehavior = MiuixScrollBehavior()
    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.setContext(context)
        viewModel.startListening()
    }

    GlassPage(
        title = stringResource(id = R.string.clash_logs),
        largeTitle = stringResource(id = R.string.clash_logs),
        subtitle = stringResource(R.string.logs_count, viewModel.logs.size),
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        actions = {
            if (viewModel.logs.isNotEmpty()) {
                GlassIconAction(
                    onClick = viewModel::clearLogs,
                    icon = Icons.Default.Clear,
                    contentDescription = stringResource(R.string.clear_logs),
                )
            }
        },
    ) { innerPadding ->
        if (viewModel.logs.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding(), start = 32.dp, end = 32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .then(Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.BugReport,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.6f),
                        modifier = Modifier.size(52.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.logs_empty_title),
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    text = stringResource(R.string.logs_empty_hint),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = bottomInset + 28.dp,
                ),
            ) {
                items(viewModel.logs) { log ->
                    LogItemCard(log = log)
                }
            }
        }
    }
}

@Composable
private fun LogItemCard(log: LogEntry) {
    val level = mapLogLevel(log.level)
    val accent = when (level) {
        LogLevelDisplay.INFO -> MiuixTheme.colorScheme.primary
        LogLevelDisplay.WARNING -> warningColor()
        LogLevelDisplay.ERROR -> MiuixTheme.colorScheme.error
        LogLevelDisplay.DEBUG -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = when (level) {
                    LogLevelDisplay.INFO -> Icons.Default.Info
                    LogLevelDisplay.WARNING -> Icons.Default.Warning
                    LogLevelDisplay.ERROR -> Icons.Default.BugReport
                    LogLevelDisplay.DEBUG -> Icons.Default.Info
                },
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = log.time,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = log.level,
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Text(
                    text = log.message,
                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

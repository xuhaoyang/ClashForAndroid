package com.github.kr328.clash.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.viewmodel.LogEntry
import com.github.kr328.clash.viewmodel.LogsViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar

enum class LogLevelDisplay {
    INFO, WARNING, ERROR, DEBUG
}

fun mapLogLevel(level: String): LogLevelDisplay {
    return when (level.uppercase()) {
        "WARNING" -> LogLevelDisplay.WARNING
        "ERROR" -> LogLevelDisplay.ERROR
        "DEBUG" -> LogLevelDisplay.DEBUG
        else -> LogLevelDisplay.INFO
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(paddingValues: androidx.compose.foundation.layout.PaddingValues) {
    val viewModel: LogsViewModel = viewModel()
    val scrollBehavior = MiuixScrollBehavior()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.setContext(context)
        viewModel.startListening()
    }

    Scaffold(
        modifier = Modifier.padding(bottom = paddingValues.calculateBottomPadding()),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = stringResource(id = R.string.clash_logs),
                largeTitle = stringResource(id = R.string.clash_logs),
                scrollBehavior = scrollBehavior,
                actions = {
                    IconButton(onClick = { viewModel.clearLogs() }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = null
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                bottom = 32.dp
            )
        ) {
            items(viewModel.logs) { log ->
                LogItemCard(log = log)
            }
        }
    }
}

@Composable
fun LogItemCard(log: LogEntry) {
    val level = mapLogLevel(log.level)
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = when (level) {
                    LogLevelDisplay.INFO -> Icons.Default.Info
                    LogLevelDisplay.WARNING -> Icons.Default.Warning
                    LogLevelDisplay.ERROR -> Icons.Default.BugReport
                    LogLevelDisplay.DEBUG -> Icons.Default.Info
                },
                contentDescription = null,
                tint = when (level) {
                    LogLevelDisplay.INFO -> MaterialTheme.colorScheme.primary
                    LogLevelDisplay.WARNING -> MaterialTheme.colorScheme.tertiary
                    LogLevelDisplay.ERROR -> MaterialTheme.colorScheme.error
                    LogLevelDisplay.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = log.time,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = log.level,
                        style = MaterialTheme.typography.labelSmall,
                        color = when (level) {
                            LogLevelDisplay.INFO -> MaterialTheme.colorScheme.primary
                            LogLevelDisplay.WARNING -> MaterialTheme.colorScheme.tertiary
                            LogLevelDisplay.ERROR -> MaterialTheme.colorScheme.error
                            LogLevelDisplay.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = log.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
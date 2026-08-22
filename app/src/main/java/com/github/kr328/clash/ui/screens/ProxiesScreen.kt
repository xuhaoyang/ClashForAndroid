package com.github.kr328.clash.ui.screens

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
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.viewmodel.ProxiesViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TopAppBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxiesScreen(paddingValues: androidx.compose.foundation.layout.PaddingValues) {
    val viewModel: ProxiesViewModel = viewModel()
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val scrollBehavior = MiuixScrollBehavior()

    LaunchedEffect(viewModel) {
        viewModel.setContext(context)
        viewModel.startObserving()
    }

    val proxyGroups = viewModel.proxyGroups
    val tabs = proxyGroups.map { it.name }

    if (selectedTab >= proxyGroups.size && proxyGroups.isNotEmpty()) {
        selectedTab = 0
    }

    val currentGroup = if (proxyGroups.isNotEmpty() && selectedTab < proxyGroups.size) {
        proxyGroups[selectedTab]
    } else {
        null
    }

    val currentProxies = currentGroup?.all?.map { id ->
        val name = viewModel.getProxyNameById(id)
        val proxyInfo = viewModel.getProxyByName(name)
        val delay = viewModel.getProxyDelay(name)
        ProxyItemDisplay(
            name = name,
            delay = if (delay > 0) delay else null,
            type = proxyInfo?.type?.toString() ?: "",
            isTimeout = delay == -1L
        )
    } ?: emptyList()

    val selectedProxyName = currentGroup?.let { viewModel.getProxyNameById(it.now) } ?: ""

    Scaffold(
        modifier = Modifier.padding(bottom = paddingValues.calculateBottomPadding()),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = stringResource(id = R.string.clash_proxy_manage),
                largeTitle = stringResource(id = R.string.clash_proxy_manage),
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            if (viewModel.proxyGroups.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (currentGroup != null) {
                            val proxyNames = currentGroup.all.map { id ->
                                viewModel.getProxyNameById(id)
                            }
                            viewModel.testUrl(proxyNames)
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(id = R.string.url_test),
                        fontSize = 14.sp
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (viewModel.isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "加载中...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            } else if (!viewModel.isServiceConnected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "服务未连接",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            } else if (viewModel.proxyGroups.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cloud,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "暂无代理组",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "请先导入配置文件",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            } else {
                if (tabs.isNotEmpty()) {
                    top.yukonga.miuix.kmp.basic.TabRow(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        selectedTabIndex = selectedTab,
                        tabs = tabs,
                        onTabSelected = { selectedTab = it }
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                        .padding(horizontal = 20.dp)
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        top = 8.dp,
                        bottom = 100.dp
                    )
                ) {
                    items(currentProxies) { proxy ->
                        ProxyItemCard(
                            proxy = proxy,
                            isSelected = proxy.name == selectedProxyName,
                            onClick = {
                                currentGroup?.let { group ->
                                    viewModel.selectProxy(group.name, proxy.name)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

data class ProxyItemDisplay(
    val name: String,
    val delay: Long? = null,
    val type: String = "",
    val isTimeout: Boolean = false
)

@Composable
fun ProxyItemCard(
    proxy: ProxyItemDisplay,
    isSelected: Boolean,
    onClick: () -> Unit = {}
) {
    top.yukonga.miuix.kmp.basic.Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isSelected) top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.primary
                    else Color.Transparent
                )
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Cloud,
                contentDescription = null,
                tint = if (isSelected)
                    top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onPrimary
                else
                    top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = proxy.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected)
                        top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onPrimary
                    else
                        MaterialTheme.colorScheme.onSurface
                )
                if (proxy.type.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = proxy.type.uppercase(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isSelected)
                            top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onPrimaryContainer
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (proxy.isTimeout) {
                Text(
                    text = "超时",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isSelected) {
                        top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            } else if (proxy.delay != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.SignalCellularAlt,
                        contentDescription = null,
                        tint = if (isSelected) {
                            top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onPrimary
                        } else {
                            when {
                                proxy.delay < 100 -> MaterialTheme.colorScheme.primary
                                proxy.delay < 200 -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.error
                            }
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "${proxy.delay}ms",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) {
                            top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onPrimary
                        } else {
                            when {
                                proxy.delay < 100 -> MaterialTheme.colorScheme.primary
                                proxy.delay < 200 -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.error
                            }
                        }
                    )
                }
            }
        }
    }
}
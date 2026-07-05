package com.github.kr328.clash.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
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
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxiesScreen() {
    val viewModel: ProxiesViewModel = viewModel()
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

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
        val delay = viewModel.getProxyDelay(name).toInt()
        ProxyItemDisplay(name = name, delay = delay.takeIf { it > 0 }, type = proxyInfo?.type?.toString() ?: "")
    } ?: emptyList()

    val selectedProxyName = currentGroup?.let { viewModel.getProxyNameById(it.now) } ?: ""

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(id = R.string.clash_proxy_manage)
            )
        },
        floatingActionButton = {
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
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (tabs.isNotEmpty()) {
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title) }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(currentProxies) { proxy ->
                    ProxyItemCard(
                        proxy = proxy,
                        isSelected = proxy.name == selectedProxyName,
                        onClick = {
                            currentGroup?.let { group ->
                                if (group.type == com.github.kr328.clash.core.model.ProxyPacket.Type.SELECT) {
                                    viewModel.selectProxy(group.name, proxy.name)
                                }
                            }
                        }
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(80.dp))
                }
            }
        }
    }
}

data class ProxyItemDisplay(
    val name: String,
    val delay: Int? = null,
    val type: String = ""
)

@Composable
fun ProxyItemCard(
    proxy: ProxyItemDisplay,
    isSelected: Boolean,
    onClick: () -> Unit = {}
) {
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
            Icon(
                imageVector = Icons.Default.Cloud,
                contentDescription = null,
                tint = if (isSelected)
                    MaterialTheme.colorScheme.secondary
                else
                    MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = proxy.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (proxy.type.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = proxy.type.uppercase(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (proxy.delay != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.SignalCellularAlt,
                        contentDescription = null,
                        tint = when {
                            proxy.delay < 100 -> MaterialTheme.colorScheme.primary
                            proxy.delay < 200 -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "${proxy.delay}ms",
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            proxy.delay < 100 -> MaterialTheme.colorScheme.primary
                            proxy.delay < 200 -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.error
                        }
                    )
                }
            }
        }
    }
}
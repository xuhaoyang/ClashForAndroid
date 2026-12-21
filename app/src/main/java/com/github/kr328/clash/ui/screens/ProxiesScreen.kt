package com.github.kr328.clash.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.ui.components.GlassActionButton
import com.github.kr328.clash.ui.components.GlassPage
import com.github.kr328.clash.ui.theme.warningColor
import com.github.kr328.clash.viewmodel.ProxiesViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ProxiesScreen(
    backdrop: LayerBackdrop,
    bottomInset: Dp,
) {
    val viewModel: ProxiesViewModel = viewModel()
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val scrollBehavior = MiuixScrollBehavior()

    LaunchedEffect(viewModel) {
        viewModel.setContext(context)
        viewModel.startObserving()
        // The ViewModel survives tab switches; force a fresh read whenever this
        // tab enters composition so a profile imported on another tab is visible.
        viewModel.refresh()
    }

    val proxyGroups = viewModel.proxyGroups
    val tabs = proxyGroups.map { it.name }

    if (selectedTab >= proxyGroups.size && proxyGroups.isNotEmpty()) {
        selectedTab = 0
    }

    val currentGroup = proxyGroups.getOrNull(selectedTab)
    val currentProxies = currentGroup?.all?.map { id ->
        val name = viewModel.getProxyNameById(id)
        val proxyInfo = viewModel.getProxyByName(name)
        val delay = viewModel.getProxyDelay(name)
        ProxyItemDisplay(
            name = name,
            delay = if (delay > 0) delay else null,
            type = proxyInfo?.type?.toString() ?: "",
            isTimeout = delay == -1L,
        )
    } ?: emptyList()
    val isSelectable = currentGroup?.type == com.github.kr328.clash.core.model.ProxyPacket.Type.SELECT
    val selectedProxyName = currentGroup?.let { viewModel.getProxyNameById(it.now) } ?: ""

    GlassPage(
        title = stringResource(id = R.string.clash_proxy_manage),
        largeTitle = stringResource(id = R.string.clash_proxy_manage),
        subtitle = if (proxyGroups.isNotEmpty()) {
            stringResource(R.string.proxy_groups_count, proxyGroups.size)
        } else {
            stringResource(R.string.proxy_no_groups_subtitle)
        },
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        bottomContent = {
            if (tabs.size > 1) {
                GlassScrollableTabRow(
                    tabs = tabs,
                    selectedIndex = selectedTab.coerceIn(0, tabs.lastIndex),
                    onSelect = { selectedTab = it },
                    backdrop = backdrop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        },
        floatingActionButtonBottomPadding = bottomInset,
        floatingActionButton = {
            if (proxyGroups.isNotEmpty()) {
                GlassActionButton(
                    text = stringResource(id = R.string.url_test),
                    onClick = {
                        currentGroup?.let { group ->
                            viewModel.testUrl(group.all.map { viewModel.getProxyNameById(it) })
                        }
                    },
                    backdrop = backdrop,
                    modifier = Modifier
                        .fillMaxWidth(),
                    icon = Icons.Default.Refresh,
                    loading = viewModel.isTesting,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            val profileError = viewModel.profileError
            when {
                profileError != null && proxyGroups.isEmpty() -> CenteredState(
                    title = stringResource(R.string.profile_load_failed),
                    subtitle = profileError,
                    loading = false,
                    modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
                )
                viewModel.isLoading && proxyGroups.isEmpty() -> CenteredState(
                    title = stringResource(R.string.loading),
                    subtitle = null,
                    loading = true,
                    modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
                )
                !viewModel.isServiceConnected && proxyGroups.isEmpty() -> CenteredState(
                    title = stringResource(R.string.proxies_service_disconnected),
                    subtitle = stringResource(R.string.proxies_service_disconnected_hint),
                    loading = false,
                    modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
                )
                proxyGroups.isEmpty() -> CenteredState(
                    title = stringResource(R.string.proxies_empty),
                    subtitle = stringResource(R.string.proxies_empty_hint),
                    loading = false,
                    modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
                )
                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        end = 16.dp,
                        bottom = bottomInset + 116.dp,
                    ),
                ) {
                    viewModel.profileError?.let { error ->
                        item(key = "profile-error") {
                            ProfileErrorBanner(message = error)
                        }
                    }
                    items(currentProxies, key = { it.name }) { proxy ->
                        ProxyItemCard(
                            proxy = proxy,
                            isSelected = proxy.name == selectedProxyName,
                            selectable = isSelectable,
                            onClick = {
                                currentGroup?.let { group ->
                                    viewModel.selectProxy(group.name, proxy.name)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileErrorBanner(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(
            color = MiuixTheme.colorScheme.errorContainer,
            contentColor = MiuixTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.profile_load_failed),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = message,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun CenteredState(
    title: String,
    subtitle: String?,
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
        } else {
            Icon(
                imageVector = Icons.Default.Cloud,
                contentDescription = null,
                modifier = Modifier.size(60.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.65f),
            )
        }
        Text(
            text = title,
            color = MiuixTheme.colorScheme.onBackground,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

data class ProxyItemDisplay(
    val name: String,
    val delay: Long? = null,
    val type: String = "",
    val isTimeout: Boolean = false,
)

@Composable
private fun ProxyItemCard(
    proxy: ProxyItemDisplay,
    isSelected: Boolean,
    selectable: Boolean,
    onClick: () -> Unit = {},
) {
    val background = if (isSelected) {
        MiuixTheme.colorScheme.primaryContainer
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    val foreground = if (isSelected) {
        MiuixTheme.colorScheme.onPrimaryContainer
    } else {
        MiuixTheme.colorScheme.onSurfaceContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = background, contentColor = foreground),
        onClick = if (selectable) onClick else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Cloud,
                    contentDescription = null,
                    tint = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    text = proxy.name,
                    color = foreground,
                    fontSize = 16.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (proxy.type.isNotEmpty()) {
                    Text(
                        text = proxy.type.uppercase(),
                        color = foreground.copy(alpha = 0.58f),
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }

            when {
                proxy.isTimeout -> LatencyBadge(stringResource(R.string.timeout), MiuixTheme.colorScheme.error)
                proxy.delay != null -> {
                    val latencyColor = when {
                        proxy.delay < 100 -> MiuixTheme.colorScheme.primary
                        proxy.delay < 200 -> warningColor()
                        else -> MiuixTheme.colorScheme.error
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.SignalCellularAlt,
                            contentDescription = null,
                            tint = latencyColor,
                            modifier = Modifier.size(16.dp),
                        )
                        SpacerWidth(4.dp)
                        Text(
                            text = "${proxy.delay}ms",
                            color = latencyColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                isSelected -> Text(
                    text = stringResource(R.string.selected),
                    color = MiuixTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun LatencyBadge(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text = text,
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun SpacerWidth(width: Dp) {
    Box(modifier = Modifier.width(width))
}

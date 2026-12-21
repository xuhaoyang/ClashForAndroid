package com.github.kr328.clash.ui.screens

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.SelectAll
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
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.ui.components.GlassBackButton
import com.github.kr328.clash.ui.components.GlassIconAction
import com.github.kr328.clash.ui.components.GlassPage
import com.github.kr328.clash.viewmodel.SettingsViewModel
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AccessControlScreen(
    backdrop: LayerBackdrop,
    bottomInset: Dp,
    onBack: () -> Unit,
) {
    val viewModel: SettingsViewModel = viewModel()
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()

    LaunchedEffect(viewModel) {
        viewModel.setContext(context)
        viewModel.startObserving()
        viewModel.loadInstalledApps(context)
    }

    GlassPage(
        title = stringResource(R.string.proxy_setting_vpn_setting_access_control),
        largeTitle = stringResource(R.string.proxy_setting_vpn_setting_access_control),
        subtitle = if (viewModel.accessControlMode == 0) {
            stringResource(R.string.access_setting_allow_all)
        } else {
            stringResource(R.string.access_selected_count, viewModel.accessControlApps.size)
        },
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        navigationIcon = { GlassBackButton(onClick = onBack) },
        actions = {
            if (viewModel.accessControlMode != 0) {
                GlassIconAction(
                    onClick = viewModel::selectAllApps,
                    icon = Icons.Default.SelectAll,
                    contentDescription = stringResource(R.string.access_setting_select_all),
                )
                GlassIconAction(
                    onClick = viewModel::invertSelection,
                    icon = Icons.Default.FlipCameraAndroid,
                    contentDescription = stringResource(R.string.access_setting_select_invert),
                )
                GlassIconAction(
                    onClick = viewModel::clearSelection,
                    icon = Icons.Default.Clear,
                    contentDescription = stringResource(R.string.access_setting_clean_selection),
                )
            }
        },
    ) { innerPadding ->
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
                bottom = bottomInset + 30.dp,
            ),
        ) {
            item {
                ModeSelectorCard(
                    selectedMode = viewModel.accessControlMode,
                    onModeSelected = viewModel::updateAccessControlMode,
                )
            }

            if (viewModel.accessControlMode != 0) {
                if (!viewModel.appsLoaded) {
                    item {
                        Text(
                            text = stringResource(R.string.access_setting_loading),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                        )
                    }
                } else {
                    items(viewModel.installedApps, key = { it.packageName }) { app ->
                        AppItemRow(
                            appName = app.name,
                            packageName = app.packageName,
                            icon = app.icon,
                            selected = viewModel.accessControlApps.contains(app.packageName),
                            onToggle = { viewModel.toggleAppSelected(app.packageName) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeSelectorCard(
    selectedMode: Int,
    onModeSelected: (Int) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            ModeItem(
                title = stringResource(R.string.access_setting_allow_all),
                subtitle = stringResource(R.string.access_setting_allow_all_summary),
                selected = selectedMode == 0,
                onClick = { onModeSelected(0) },
            )
            ModeItem(
                title = stringResource(R.string.access_setting_allow),
                subtitle = stringResource(R.string.access_setting_allow_summary),
                selected = selectedMode == 1,
                onClick = { onModeSelected(1) },
            )
            ModeItem(
                title = stringResource(R.string.access_setting_disallow),
                subtitle = stringResource(R.string.access_setting_disallow_summary),
                selected = selectedMode == 2,
                onClick = { onModeSelected(2) },
            )
        }
    }
}

@Composable
private fun ModeItem(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        ) {
            Text(
                text = title,
                color = MiuixTheme.colorScheme.onSurfaceContainer,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun AppItemRow(
    appName: String,
    packageName: String,
    icon: Drawable,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(
            color = if (selected) MiuixTheme.colorScheme.primaryContainer else MiuixTheme.colorScheme.surfaceContainer,
        ),
        onClick = onToggle,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = rememberDrawablePainter(icon),
                contentDescription = null,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    text = appName,
                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = packageName,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Checkbox(
                state = ToggleableState(selected),
                onClick = null,
            )
        }
    }
}

package com.github.kr328.clash.ui.screens

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.FlipRight
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.preference.CheckboxLocation
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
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
                    icon = MiuixIcons.Symbol.SelectAll,
                    contentDescription = stringResource(R.string.access_setting_select_all),
                )
                GlassIconAction(
                    onClick = viewModel::invertSelection,
                    icon = MiuixIcons.Symbol.FlipRight,
                    contentDescription = stringResource(R.string.access_setting_select_invert),
                )
                GlassIconAction(
                    onClick = viewModel::clearSelection,
                    icon = MiuixIcons.Symbol.Clear,
                    contentDescription = stringResource(R.string.access_setting_clean_selection),
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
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
                        MiuixText(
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
        RadioButtonPreference(
            title = stringResource(R.string.access_setting_allow_all),
            summary = stringResource(R.string.access_setting_allow_all_summary),
            selected = selectedMode == 0,
            onClick = { onModeSelected(0) },
        )
        RadioButtonPreference(
            title = stringResource(R.string.access_setting_allow),
            summary = stringResource(R.string.access_setting_allow_summary),
            selected = selectedMode == 1,
            onClick = { onModeSelected(1) },
        )
        RadioButtonPreference(
            title = stringResource(R.string.access_setting_disallow),
            summary = stringResource(R.string.access_setting_disallow_summary),
            selected = selectedMode == 2,
            onClick = { onModeSelected(2) },
        )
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
    Card(modifier = Modifier.fillMaxWidth()) {
        CheckboxPreference(
            title = appName,
            summary = packageName,
            checked = selected,
            onCheckedChange = { onToggle() },
            modifier = Modifier.fillMaxWidth(),
            checkboxLocation = CheckboxLocation.End,
            startAction = {
                Image(
                    painter = rememberDrawablePainter(icon),
                    contentDescription = null,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            },
        )
    }
}

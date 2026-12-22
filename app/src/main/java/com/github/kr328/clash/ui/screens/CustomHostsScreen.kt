package com.github.kr328.clash.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.ui.components.GlassBackButton
import com.github.kr328.clash.ui.components.GlassIconAction
import com.github.kr328.clash.ui.components.GlassPage
import com.github.kr328.clash.ui.components.SymbolIcon
import com.github.kr328.clash.viewmodel.CustomHostsViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun CustomHostsScreen(
    backdrop: LayerBackdrop,
    bottomInset: Dp,
    onBack: () -> Unit,
) {
    val viewModel: CustomHostsViewModel = viewModel()
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    var hostsText by remember { mutableStateOf("") }

    LaunchedEffect(viewModel) {
        viewModel.startObserving()
    }
    LaunchedEffect(viewModel.customHosts) {
        hostsText = viewModel.customHosts
    }
    val validation = remember(hostsText) { viewModel.validate(hostsText) }

    fun saveHosts() {
        if (viewModel.isSaving) return
        viewModel.saveHosts(hostsText) { success, message ->
            if (success) {
                Toast.makeText(context, context.getString(R.string.hosts_saved, message), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, context.getString(R.string.hosts_save_failed, message), Toast.LENGTH_LONG).show()
            }
        }
    }

    GlassPage(
        title = stringResource(id = R.string.custom_hosts_title),
        largeTitle = stringResource(id = R.string.custom_hosts_title),
        subtitle = if (validation.isValid) {
            stringResource(R.string.hosts_entry_count, validation.hosts.size)
        } else {
            stringResource(R.string.hosts_error_count, validation.errors.size)
        },
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        navigationIcon = { GlassBackButton(onClick = onBack) },
        actions = {
            GlassIconAction(
                onClick = { saveHosts() },
                icon = MiuixIcons.Symbol.Ok,
                contentDescription = stringResource(R.string.save_hosts),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = innerPadding.calculateTopPadding() + 10.dp,
                end = 16.dp,
                bottom = bottomInset + 30.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MiuixText(
                                text = stringResource(R.string.custom_hosts_input),
                                color = MiuixTheme.colorScheme.onSurfaceContainer,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (validation.isValid) {
                                MiuixText(
                                    text = stringResource(R.string.hosts_valid),
                                    color = MiuixTheme.colorScheme.primary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            } else {
                                MiuixText(
                                    text = stringResource(R.string.hosts_invalid),
                                    color = MiuixTheme.colorScheme.error,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .height(300.dp),
                        ) {
                            BasicTextField(
                                value = hostsText,
                                onValueChange = { hostsText = it },
                                modifier = Modifier.fillMaxSize(),
                                textStyle = MiuixTheme.textStyles.body1.copy(
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                ),
                                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                decorationBox = { innerTextField ->
                                    if (hostsText.isEmpty()) {
                                        MiuixText(
                                            text = stringResource(id = R.string.custom_hosts_hint),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            fontSize = 14.sp,
                                        )
                                    }
                                    innerTextField()
                                },
                            )
                        }
                        if (!validation.isValid) {
                            Column(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                validation.errors.take(4).forEach { error ->
                                    MiuixText(
                                        text = error,
                                        color = MiuixTheme.colorScheme.error,
                                        fontSize = 12.sp,
                                    )
                                }
                                if (validation.errors.size > 4) {
                                    MiuixText(
                                        text = "+${validation.errors.size - 4}",
                                        color = MiuixTheme.colorScheme.error,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SymbolIcon(
                                symbol = MiuixIcons.Symbol.Info,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            MiuixText(
                                text = stringResource(id = R.string.custom_hosts_format_title),
                                color = MiuixTheme.colorScheme.onSurfaceContainer,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 10.dp),
                            )
                        }
                        MiuixText(
                            text = stringResource(id = R.string.custom_hosts_format_desc),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

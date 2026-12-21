package com.github.kr328.clash.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.kr328.clash.R
import com.github.kr328.clash.ui.components.GlassBackButton
import com.github.kr328.clash.ui.components.GlassPage
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class OpenSourceEntry(
    val title: String,
    val description: String,
    val url: String,
)

@Composable
fun OpenSourceScreen(
    backdrop: LayerBackdrop,
    bottomInset: Dp,
    onBack: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val uriHandler = LocalUriHandler.current
    val entries = listOf(
        OpenSourceEntry("Miuix", stringResource(R.string.oss_miuix_desc), "https://github.com/compose-miuix-ui/miuix"),
        OpenSourceEntry("Clash for Android", stringResource(R.string.oss_clash_desc), "https://github.com/Kr328/ClashForAndroidDeprecated"),
        OpenSourceEntry("FlClash", stringResource(R.string.oss_flclash_desc), "https://github.com/chen08209/FlClash"),
        OpenSourceEntry("mihomo", stringResource(R.string.oss_mihomo_desc), "https://github.com/MetaCubeX/mihomo"),
        OpenSourceEntry("Jetpack Compose", stringResource(R.string.oss_compose_desc), "https://developer.android.com/jetpack/compose"),
        OpenSourceEntry("Room", stringResource(R.string.oss_room_desc), "https://developer.android.com/jetpack/androidx/releases/room"),
        OpenSourceEntry("Coil", stringResource(R.string.oss_coil_desc), "https://coil-kt.github.io/coil/"),
        OpenSourceEntry("Kotlin Serialization", stringResource(R.string.oss_serialization_desc), "https://github.com/Kotlin/kotlinx.serialization"),
    )

    GlassPage(
        title = stringResource(R.string.open_source_title),
        largeTitle = stringResource(R.string.open_source_title),
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        navigationIcon = { GlassBackButton(onClick = onBack) },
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(entries, key = { it.title }) { entry ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { runCatching { uriHandler.openUri(entry.url) } },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.title,
                                color = MiuixTheme.colorScheme.onSurfaceContainer,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = entry.description,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = stringResource(R.string.open_project_page),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

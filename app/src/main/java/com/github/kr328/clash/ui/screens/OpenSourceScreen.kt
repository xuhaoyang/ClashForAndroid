package com.github.kr328.clash.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun OpenSourceScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()

    Scaffold(
        topBar = {
            TopAppBar(
                title = "使用的开源项目",
                largeTitle = "使用的开源项目",
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .clickable { onBack() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = paddingValues.calculateTopPadding(), bottom = 80.dp)
        ) {
            item {
                OpenSourceCard(
                    title = "MiuiX",
                    description = "本项目使用 Compose MiuiX UI 库",
                    url = "https://github.com/compose-miuix-ui/miuix",
                    context = context
                )
            }

            item {
                OpenSourceCard(
                    title = "Clash for Android",
                    description = "本项目基于 Clash for Android 二次开发",
                    url = "https://github.com/Kr328/ClashForAndroidDeprecated",
                    context = context
                )
            }
            
            item {
                OpenSourceCard(
                    title = "FlClash",
                    description = "添加了 FlClash 部分特性，支持 FlClash 代理",
                    url = "https://github.com/chen08209/FlClash",
                    context = context
                )
            }

            item {
                OpenSourceCard(
                    title = "Clash Meta",
                    description = "Clash Meta Mihomo 核心",
                    url = "https://github.com/MetaCubeX/mihomo",
                    context = context
                )
            }

            item {
                OpenSourceCard(
                    title = "Jetpack Compose",
                    description = "Android Jetpack Compose UI框架",
                    url = "https://developer.android.com/jetpack/compose",
                    context = context
                )
            }

            item {
                OpenSourceCard(
                    title = "Room",
                    description = "Android Room 数据库",
                    url = "https://developer.android.com/jetpack/androidx/releases/room",
                    context = context
                )
            }

            item {
                OpenSourceCard(
                    title = "Coil",
                    description = "图像加载库",
                    url = "https://coil-kt.github.io/coil/",
                    context = context
                )
            }

            item {
                OpenSourceCard(
                    title = "Kotlin Serialization",
                    description = "Kotlin 序列化库",
                    url = "https://github.com/Kotlin/kotlinx.serialization",
                    context = context
                )
            }

            item {
                OpenSourceCard(
                    title = "Accompanist",
                    description = "Compose 实用组件库",
                    url = "https://github.com/google/accompanist",
                    context = context
                )
            }
        }
    }
}

@Composable
fun OpenSourceCard(
    title: String,
    description: String,
    url: String,
    context: android.content.Context
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = title,
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface
                ),
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Text(
                text = description,
                style = TextStyle(
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                ),
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Text(
                text = "点击进入项目主页",
                style = TextStyle(
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .clickable {
                        val intent = android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(url)
                        )
                        context.startActivity(intent)
                    }
            )
        }
    }
    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "本项目使用（或引用）了以上开源项目的全部（或部分）代码，感谢开源项目开发者的贡献。",
                            style = TextStyle(
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            ),
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
    }
}
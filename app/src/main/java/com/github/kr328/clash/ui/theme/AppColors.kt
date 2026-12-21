package com.github.kr328.clash.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** App-owned semantic warning colour; Miuix intentionally has no built-in warning role. */
@Composable
fun warningColor(): Color {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    return if (isDark) Color(0xFFFFB74D) else Color(0xFFA85A00)
}

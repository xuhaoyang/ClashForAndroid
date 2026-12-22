package com.github.kr328.clash.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController as MiuixThemeController

@Composable
fun ClashUltraTheme(
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = ThemeController.isDark(ThemeController.mode, systemDark)
    val colorSchemeMode = if (darkTheme) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight
    val controller = remember(colorSchemeMode) { MiuixThemeController(colorSchemeMode = colorSchemeMode) }

    MiuixTheme(controller = controller) {
        content()
    }
}

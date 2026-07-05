package com.github.kr328.clash.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

object ThemeController {
    var isDarkMode by mutableStateOf(false)
        private set

    fun toggleDarkMode() {
        isDarkMode = !isDarkMode
    }

    fun updateDarkMode(dark: Boolean) {
        isDarkMode = dark
    }
}

val lightStatusBarColor = Color(0xFFF8F9FF)
val lightNavigationBarColor = Color(0xFFF8F9FF)
val darkStatusBarColor = Color(0xFF111418)
val darkNavigationBarColor = Color(0xFF111418)
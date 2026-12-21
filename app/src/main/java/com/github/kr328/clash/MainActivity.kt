package com.github.kr328.clash

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.github.kr328.clash.ui.components.MainScreen
import com.github.kr328.clash.ui.theme.ClashUltraTheme
import com.github.kr328.clash.ui.theme.ThemeController
import com.github.kr328.clash.utils.ServiceUtils
import com.github.kr328.clash.viewmodel.ServiceProvider
import top.yukonga.miuix.kmp.theme.MiuixTheme

class MainActivity : ComponentActivity() {
    companion object {
        const val REQUEST_VPN_PERMISSION = 1001
        const val EXTRA_START_PROXY = "com.github.kr328.clash.extra.START_PROXY"
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            ServiceUtils.startProxyService(this)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        android.util.Log.i("MainActivity", "Notification permission granted: $granted")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ThemeController.initialize(this)
        requestNotificationPermission()
        ServiceProvider.bind(this)
        handleProxyStartIntent(intent)

        setContent {
            ClashUltraTheme {
                val view = LocalView.current
                val systemDark = isSystemInDarkTheme()
                val darkTheme = ThemeController.isDark(ThemeController.mode, systemDark)

                SideEffect {
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !darkTheme
                        isAppearanceLightNavigationBars = !darkTheme
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.background),
                ) {
                    MainScreen(vpnPermissionLauncher)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleProxyStartIntent(intent)
    }

    private fun handleProxyStartIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_START_PROXY, false) != true) return
        intent.removeExtra(EXTRA_START_PROXY)
        val prepareIntent = ServiceUtils.startProxyService(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ServiceProvider.unbind()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

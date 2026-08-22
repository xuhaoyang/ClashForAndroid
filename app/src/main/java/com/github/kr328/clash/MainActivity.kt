package com.github.kr328.clash

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.github.kr328.clash.ui.components.MainScreen
import com.github.kr328.clash.ui.theme.ClashUltraTheme
import com.github.kr328.clash.ui.theme.ThemeController
import com.github.kr328.clash.ui.theme.darkNavigationBarColor
import com.github.kr328.clash.ui.theme.darkStatusBarColor
import com.github.kr328.clash.ui.theme.lightNavigationBarColor
import com.github.kr328.clash.ui.theme.lightStatusBarColor
import com.github.kr328.clash.core.event.ProcessEvent
import com.github.kr328.clash.utils.ServiceUtils
import com.github.kr328.clash.viewmodel.ServiceProvider
import com.google.accompanist.systemuicontroller.rememberSystemUiController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    companion object {
        const val REQUEST_VPN_PERMISSION = 1001
    }

    private var autoStartConnectionListener: ((Boolean) -> Unit)? = null

    private val vpnPermissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            ServiceUtils.startProxyService(this)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        android.util.Log.i("MainActivity", "Notification permission granted: $granted")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        requestNotificationPermission()

        ServiceProvider.bind(this)

        val connectionListener: (Boolean) -> Unit = { connected ->
            if (connected) {
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        ServiceProvider.service?.let { service ->
                            val status = service.getCurrentProcessStatus()
                            if (status == ProcessEvent.STOPPED) {
                                val pref = getSharedPreferences("application", Context.MODE_PRIVATE)
                                val autoStart = pref.getBoolean("auto_start_core_on_launch", true)
                                if (autoStart) {
                                    try {
                                        service.start()
                                    } catch (_: Exception) {
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
        ServiceProvider.addConnectionListener(connectionListener)
        autoStartConnectionListener = connectionListener

        setContent {
            ClashUltraTheme {
                val systemUiController = rememberSystemUiController()
                val isDarkMode = ThemeController.isDarkMode

                LaunchedEffect(isDarkMode) {
                    systemUiController.setStatusBarColor(
                        color = if (isDarkMode) darkStatusBarColor else lightStatusBarColor,
                        darkIcons = !isDarkMode
                    )
                    systemUiController.setNavigationBarColor(
                        color = if (isDarkMode) darkNavigationBarColor else lightNavigationBarColor,
                        darkIcons = !isDarkMode
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainScreen(vpnPermissionLauncher)
                }
            }
        }
    }

    override fun onDestroy() {
        autoStartConnectionListener?.let { ServiceProvider.removeConnectionListener(it) }
        autoStartConnectionListener = null
        super.onDestroy()
        ServiceProvider.unbind()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
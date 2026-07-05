package com.github.kr328.clash

import android.content.Intent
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
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    companion object {
        const val REQUEST_VPN_PERMISSION = 1001
    }

    private val vpnPermissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            ServiceUtils.startProxyService(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        ServiceProvider.bind(this)

        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(500)
            ServiceProvider.service?.let { service ->
                try {
                    val activeProfile = service.profileService.queryActiveProfile()
                    if (activeProfile != null) {
                        val status = service.getCurrentProcessStatus()
                        if (status == ProcessEvent.STOPPED) {
                            ServiceUtils.startProxyService(this@MainActivity)
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }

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
        super.onDestroy()
        ServiceProvider.unbind()
    }
}
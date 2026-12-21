package com.github.kr328.clash.viewmodel

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.kr328.clash.MainApplication
import com.github.kr328.clash.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppInfo(
    val packageName: String,
    val name: String,
    val icon: Drawable
)

class SettingsViewModel : ViewModel() {
    var ipv6Enabled by mutableStateOf(false)
        private set

    var bypassPrivateNetwork by mutableStateOf(false)
        private set

    var proxyMode by mutableStateOf(MainApplication.PROXY_MODE_VPN)
        private set

    var startOnBoot by mutableStateOf(false)
        private set

    var isLoaded by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    var accessControlMode by mutableStateOf(0)
        private set

    var accessControlApps by mutableStateOf<Set<String>>(emptySet())
        private set

    var installedApps by mutableStateOf<List<AppInfo>>(emptyList())
        private set

    var appsLoaded by mutableStateOf(false)
        private set

    private var appContext: Context? = null
    private var connectionListener: ((Boolean) -> Unit)? = null

    fun setContext(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            loadApplicationPreferences()
        }
    }

    fun startObserving() {
        if (connectionListener != null) return
        val listener: (Boolean) -> Unit = { connected ->
            if (connected) loadSettings()
        }
        connectionListener = listener
        ServiceProvider.addConnectionListener(listener)
    }

    private fun loadApplicationPreferences() {
        val ctx = appContext ?: return
        val prefs = ctx.getSharedPreferences("application", Context.MODE_PRIVATE)
        proxyMode = prefs.getString(MainApplication.KEY_PROXY_MODE, MainApplication.PROXY_MODE_VPN)
            ?: MainApplication.PROXY_MODE_VPN
        startOnBoot = prefs.getBoolean(MainApplication.KEY_START_ON_BOOT, false)
    }

    fun loadSettings() {
        viewModelScope.launch(Dispatchers.IO) {
            val service = ServiceProvider.service
            if (service == null) {
                withContext(Dispatchers.Main) { isLoaded = true }
                return@launch
            }
            try {
                val settings = service.settingService
                val ipv6 = settings.isIPv6Enabled
                val bypass = settings.isBypassPrivateNetwork
                val mode = settings.accessControlMode
                val apps = settings.accessControlApps.toSet()
                withContext(Dispatchers.Main) {
                    ipv6Enabled = ipv6
                    bypassPrivateNetwork = bypass
                    accessControlMode = mode
                    accessControlApps = apps
                    errorMessage = null
                    isLoaded = true
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isLoaded = true
                    errorMessage = e.message ?: "Unable to read service settings"
                }
            }
        }
    }

    fun updateIPv6Enabled(enabled: Boolean) {
        ipv6Enabled = enabled
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val service = ServiceProvider.service ?: return@launch
                service.settingService.setIPv6Enabled(enabled)
                // Apply the new DNS/IPv6 runtime setting immediately. The TUN
                // interface itself reads this value when it is next established.
                service.setIPv6Enabled(enabled)
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    errorMessage = e.message ?: "Unable to update IPv6 setting"
                }
            }
        }
    }

    fun updateBypassPrivateNetwork(enabled: Boolean) {
        bypassPrivateNetwork = enabled
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.settingService?.setBypassPrivateNetwork(enabled)
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    errorMessage = e.message ?: "Unable to update private-network setting"
                }
            }
        }
    }

    fun updateProxyMode(mode: String) {
        if (mode != MainApplication.PROXY_MODE_VPN && mode != MainApplication.PROXY_MODE_PROXY_ONLY) return
        proxyMode = mode
        appContext?.getSharedPreferences("application", Context.MODE_PRIVATE)
            ?.edit()?.putString(MainApplication.KEY_PROXY_MODE, mode)?.apply()
    }

    fun updateStartOnBoot(enabled: Boolean) {
        startOnBoot = enabled
        appContext?.getSharedPreferences("application", Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(MainApplication.KEY_START_ON_BOOT, enabled)?.apply()
    }

    fun loadAccessControl() {
        loadSettings()
    }

    fun loadInstalledApps(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = context.packageManager
            val exclude = context.resources.getStringArray(R.array.default_disallow_application).toSet()

            val apps = runCatching {
                pm.getInstalledApplications(0)
                    .filterNot { exclude.contains(it.packageName) }
                    .map { app ->
                        AppInfo(
                            packageName = app.packageName,
                            name = app.loadLabel(pm).toString(),
                            icon = app.loadIcon(pm)
                        )
                    }
                    .sortedBy { it.name.lowercase() }
            }.getOrElse { emptyList() }

            withContext(Dispatchers.Main) {
                installedApps = apps
                appsLoaded = true
            }
        }
    }

    fun updateAccessControlMode(mode: Int) {
        accessControlMode = mode
        saveAccessControl()
    }

    fun toggleAppSelected(packageName: String) {
        accessControlApps = if (accessControlApps.contains(packageName)) {
            accessControlApps - packageName
        } else {
            accessControlApps + packageName
        }
        saveAccessControl()
    }

    fun selectAllApps() {
        accessControlApps = installedApps.map { it.packageName }.toSet()
        saveAccessControl()
    }

    fun invertSelection() {
        val all = installedApps.map { it.packageName }.toSet()
        accessControlApps = all - accessControlApps
        saveAccessControl()
    }

    fun clearSelection() {
        accessControlApps = emptySet()
        saveAccessControl()
    }

    private fun saveAccessControl() {
        val mode = accessControlMode
        val apps = accessControlApps.toTypedArray()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.settingService?.setAccessControl(mode, apps)
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    errorMessage = e.message ?: "Unable to save access control"
                }
            }
        }
    }

    fun saveAccessControlNow() {
        saveAccessControl()
    }

    fun clearError() {
        errorMessage = null
    }

    override fun onCleared() {
        super.onCleared()
        connectionListener?.let { ServiceProvider.removeConnectionListener(it) }
        connectionListener = null
    }
}

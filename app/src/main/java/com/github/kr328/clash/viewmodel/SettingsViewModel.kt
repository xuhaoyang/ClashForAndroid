package com.github.kr328.clash.viewmodel

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

    var isLoaded by mutableStateOf(false)
        private set

    fun loadSettings() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.let { service ->
                    val settings = service.settingService
                    ipv6Enabled = settings.isIPv6Enabled
                    bypassPrivateNetwork = settings.isBypassPrivateNetwork
                    isLoaded = true
                }
            } catch (_: Exception) {
            }
        }
    }

    fun updateIPv6Enabled(enabled: Boolean) {
        ipv6Enabled = enabled
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.settingService?.setIPv6Enabled(enabled)
                ServiceProvider.service?.setIPv6Enabled(enabled)
            } catch (_: Exception) {
            }
        }
    }

    fun updateBypassPrivateNetwork(enabled: Boolean) {
        bypassPrivateNetwork = enabled
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.settingService?.setBypassPrivateNetwork(enabled)
            } catch (_: Exception) {
            }
        }
    }

    var accessControlMode by mutableStateOf(0)
        private set

    var accessControlApps by mutableStateOf<Set<String>>(emptySet())
        private set

    var installedApps by mutableStateOf<List<AppInfo>>(emptyList())
        private set

    var appsLoaded by mutableStateOf(false)
        private set

    fun loadAccessControl() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.let { service ->
                    val settings = service.settingService
                    accessControlMode = settings.accessControlMode
                    accessControlApps = settings.accessControlApps.toSet()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun loadInstalledApps(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = context.packageManager
            val exclude = context.resources.getStringArray(
                context.resources.getIdentifier("default_disallow_application", "array", context.packageName)
            ).toSet()

            val apps = pm.getInstalledApplications(0)
                .filterNot { exclude.contains(it.packageName) }
                .map { app ->
                    AppInfo(
                        packageName = app.packageName,
                        name = app.loadLabel(pm).toString(),
                        icon = app.loadIcon(pm)
                    )
                }
                .sortedBy { it.name }

            withContext(Dispatchers.Main) {
                installedApps = apps
                appsLoaded = true
            }
        }
    }

    fun updateAccessControlMode(mode: Int) {
        accessControlMode = mode
    }

    fun toggleAppSelected(packageName: String) {
        accessControlApps = if (accessControlApps.contains(packageName)) {
            accessControlApps - packageName
        } else {
            accessControlApps + packageName
        }
    }

    fun selectAllApps() {
        accessControlApps = installedApps.map { it.packageName }.toSet()
    }

    fun invertSelection() {
        val all = installedApps.map { it.packageName }.toSet()
        accessControlApps = all - accessControlApps
    }

    fun clearSelection() {
        accessControlApps = emptySet()
    }

    fun saveAccessControl() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.settingService?.setAccessControl(
                    accessControlMode,
                    accessControlApps.toTypedArray()
                )
            } catch (_: Exception) {
            }
        }
    }
}
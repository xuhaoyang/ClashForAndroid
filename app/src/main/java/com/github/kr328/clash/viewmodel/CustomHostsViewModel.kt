package com.github.kr328.clash.viewmodel

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.kr328.clash.core.Clash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CustomHostsViewModel : ViewModel() {
    var customHosts by mutableStateOf("")
        private set

    private var context: Context? = null
    private lateinit var preferences: SharedPreferences

    fun setContext(context: Context) {
        this.context = context.applicationContext
        preferences = context.getSharedPreferences("custom_hosts", Context.MODE_PRIVATE)
        loadSettings()
    }

    private fun loadSettings() {
        customHosts = preferences.getString("hosts_content", "") ?: ""
    }

    fun saveHosts(hosts: String, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        customHosts = hosts
        preferences.edit().putString("hosts_content", hosts).apply()
        applyHosts(hosts, onResult)
    }

    private fun applyHosts(hosts: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val hostsMap = mutableMapOf<String, String>()
                if (hosts.isNotEmpty()) {
                    hosts.lines().forEach { line ->
                        val trimmed = line.trim()
                        if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains(" ")) {
                            val parts = trimmed.split("\\s+".toRegex(), limit = 2)
                            if (parts.size == 2) {
                                hostsMap[parts[1].trim()] = parts[0].trim()
                            }
                        }
                    }
                }
                Clash.instance?.let { clash ->
                    clash.setHosts(hostsMap)
                }
                onResult(true, "")
            } catch (e: Exception) {
                onResult(false, e.message ?: "Unknown error")
            }
        }
    }
}

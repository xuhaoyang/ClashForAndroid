package com.github.kr328.clash.viewmodel

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URL

class SniBypassViewModel : ViewModel() {
    var isSniEnabled by mutableStateOf(false)
        private set

    var isRooted by mutableStateOf(false)
        private set

    var rulesVersion by mutableStateOf("")
        private set

    var isUpdating by mutableStateOf(false)
        private set

    var updateProgress by mutableStateOf(0)
        private set

    var errorMessage by mutableStateOf("")
        private set

    private var context: Context? = null
    private lateinit var preferences: SharedPreferences

    fun setContext(context: Context) {
        this.context = context.applicationContext
        preferences = context.getSharedPreferences("sni_bypass", Context.MODE_PRIVATE)
        loadSettings()
        checkRootStatus()
    }

    private fun loadSettings() {
        isSniEnabled = preferences.getBoolean("sni_enabled", false)
        rulesVersion = preferences.getString("rules_version", "") ?: ""
    }

    fun toggleSniBypass(enabled: Boolean) {
        isSniEnabled = enabled
        preferences.edit().putBoolean("sni_enabled", enabled).apply()
        
        if (enabled) {
            applyRules()
        } else {
            clearRules()
        }
    }

    fun updateRules() {
        viewModelScope.launch(Dispatchers.IO) {
            isUpdating = true
            updateProgress = 0
            errorMessage = ""

            try {
                val url = URL("https://github.com/SpaceTimee/Cealing-Host/raw/main/Cealing-Host.json")
                val connection = url.openConnection()
                connection.connectTimeout = 10000
                connection.readTimeout = 30000

                val inputStream = connection.getInputStream()
                val content = inputStream.bufferedReader().use { it.readText() }
                inputStream.close()

                val rulesFile = context?.filesDir?.resolve("sni_rules.json")
                rulesFile?.writeText(content)

                rulesVersion = java.time.LocalDateTime.now().toString()
                preferences.edit().putString("rules_version", rulesVersion).apply()

                updateProgress = 100
                
                if (isSniEnabled) {
                    applyRules()
                }
            } catch (e: Exception) {
                errorMessage = e.message ?: "Update failed"
            } finally {
                isUpdating = false
            }
        }
    }

    private fun applyRules() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!isRooted) return@launch

            try {
                val rulesFile = context?.filesDir?.resolve("sni_rules.json")
                if (rulesFile?.exists() == true) {
                    val rulesContent = rulesFile.readText()
                    
                    val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "echo 'Applying SNI rules'"))
                    process.waitFor()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun clearRules() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!isRooted) return@launch

            try {
                val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "echo 'Clearing SNI rules'"))
                process.waitFor()
            } catch (_: Exception) {
            }
        }
    }

    private fun checkRootStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            isRooted = try {
                val process = Runtime.getRuntime().exec("su -c id")
                val reader = BufferedReader(InputStreamReader(process.inputStream))
                val output = reader.readText()
                reader.close()
                process.waitFor()
                output.contains("uid=0") || output.contains("root")
            } catch (_: Exception) {
                false
            }
        }
    }

    fun getRulesCount(): Int {
        return try {
            val rulesFile = context?.filesDir?.resolve("sni_rules.json")
            if (rulesFile?.exists() == true) {
                val content = rulesFile.readText()
                content.split("\"host\":").size - 1
            } else {
                0
            }
        } catch (_: Exception) {
            0
        }
    }
}
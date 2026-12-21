package com.github.kr328.clash.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.kr328.clash.core.utils.HostsParseResult
import com.github.kr328.clash.core.utils.HostsParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CustomHostsViewModel : ViewModel() {
    var customHosts by mutableStateOf("")
        private set

    var isLoading by mutableStateOf(true)
        private set

    var isSaving by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    var validationErrors by mutableStateOf<List<String>>(emptyList())
        private set

    private var connectionListener: ((Boolean) -> Unit)? = null

    fun startObserving() {
        if (connectionListener != null) return
        val listener: (Boolean) -> Unit = { connected ->
            if (connected) loadHosts()
        }
        connectionListener = listener
        ServiceProvider.addConnectionListener(listener)
    }

    fun loadHosts() {
        viewModelScope.launch(Dispatchers.IO) {
            val service = ServiceProvider.service
            if (service == null) {
                withContext(Dispatchers.Main) {
                    isLoading = false
                    errorMessage = "Service is not connected"
                }
                return@launch
            }
            try {
                val content = service.settingService.getCustomHosts()
                withContext(Dispatchers.Main) {
                    customHosts = content
                    errorMessage = null
                    isLoading = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isLoading = false
                    errorMessage = e.message ?: "Unable to load custom hosts"
                }
            }
        }
    }

    fun validate(text: String): HostsParseResult {
        return HostsParser.parse(text)
    }

    fun saveHosts(text: String, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        if (isSaving) return

        val parsed = HostsParser.parse(text)
        validationErrors = parsed.errors
        if (!parsed.isValid) {
            onResult(false, parsed.errors.firstOrNull() ?: "Invalid hosts content")
            return
        }

        isSaving = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val service = ServiceProvider.service ?: error("Service is not connected")
                service.settingService.setCustomHosts(text)
                // Reloading applies the hosts map to the active core configuration
                // immediately; no second app-process copy of the core is involved.
                service.reloadProfile()
                withContext(Dispatchers.Main) {
                    customHosts = text
                    errorMessage = null
                    isSaving = false
                    onResult(true, "${parsed.hosts.size}")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isSaving = false
                    errorMessage = e.message ?: "Unable to save custom hosts"
                    onResult(false, errorMessage ?: "Unable to save custom hosts")
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        connectionListener?.let { ServiceProvider.removeConnectionListener(it) }
        connectionListener = null
    }
}

package com.github.kr328.clash.viewmodel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.kr328.clash.core.event.ProcessEvent
import com.github.kr328.clash.core.model.GeneralPacket
import com.github.kr328.clash.service.Constants
import com.github.kr328.clash.utils.ServiceUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DashboardViewModel : ViewModel() {
    var isRunning by mutableStateOf(false)
        private set

    var downloadSpeed by mutableStateOf(0L)
        private set

    var uploadSpeed by mutableStateOf(0L)
        private set

    var downloadTotal by mutableStateOf(0L)
        private set

    var uploadTotal by mutableStateOf(0L)
        private set

    var currentMode by mutableStateOf("Rule")
        private set

    var ipAddress by mutableStateOf("---")
        private set

    var country by mutableStateOf("---")
        private set

    var activeProfileName by mutableStateOf("")
        private set

    private var isObserving = false
    private var context: Context? = null
    private var profileChangeReceiver: BroadcastReceiver? = null

    fun setContext(context: Context) {
        this.context = context.applicationContext
    }

    fun startObserving() {
        if (isObserving) return
        isObserving = true
        observeService()
        registerProfileChangeReceiver()
    }

    private fun observeService() {
        viewModelScope.launch(Dispatchers.IO) {
            while (isObserving) {
                kotlinx.coroutines.delay(1000)
                ServiceProvider.service?.let { service ->
                    try {
                        val status = service.currentProcessStatus
                        isRunning = status == ProcessEvent.STARTED

                        val general = service.queryGeneral()
                        currentMode = when (general.mode) {
                            GeneralPacket.Mode.RULE -> "Rule"
                            GeneralPacket.Mode.DIRECT -> "Direct"
                            GeneralPacket.Mode.GLOBAL -> "Global"
                        }

                        val activeProfile = service.profileService.queryActiveProfile()
                        activeProfileName = activeProfile?.name ?: ""
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun syncServiceState() {
        viewModelScope.launch(Dispatchers.IO) {
            ServiceProvider.service?.let { service ->
                try {
                    val status = service.currentProcessStatus
                    isRunning = status == ProcessEvent.STARTED

                    val general = service.queryGeneral()
                    currentMode = when (general.mode) {
                        GeneralPacket.Mode.RULE -> "Rule"
                        GeneralPacket.Mode.DIRECT -> "Direct"
                        GeneralPacket.Mode.GLOBAL -> "Global"
                    }

                    val activeProfile = service.profileService.queryActiveProfile()
                    activeProfileName = activeProfile?.name ?: ""
                } catch (_: Exception) {
                }
            }
        }
    }

    fun startProxy(context: android.content.Context): android.content.Intent? {
        return ServiceUtils.startProxyService(context)
    }

    fun stopProxy() {
        viewModelScope.launch(Dispatchers.IO) {
            context?.let { ctx ->
                try {
                    ctx.stopService(Intent(ctx, com.github.kr328.clash.service.TunService::class.java))
                    ctx.stopService(Intent(ctx, com.github.kr328.clash.service.ClashService::class.java))
                    isRunning = false
                } catch (_: Exception) {
                }
            }
        }
    }

    fun setMode(mode: String) {
        viewModelScope.launch(Dispatchers.IO) {
            ServiceProvider.service?.let { service ->
                try {
                    service.setMode(mode)
                    currentMode = mode
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun registerProfileChangeReceiver() {
        context?.let { ctx ->
            profileChangeReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == Constants.CLASH_PROFILE_CHANGED_ACTION) {
                        viewModelScope.launch(Dispatchers.IO) {
                            ServiceProvider.service?.let { service ->
                                try {
                                    val activeProfile = service.profileService.queryActiveProfile()
                                    activeProfileName = activeProfile?.name ?: ""
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(profileChangeReceiver, IntentFilter(Constants.CLASH_PROFILE_CHANGED_ACTION), Context.RECEIVER_NOT_EXPORTED)
            } else {
                ctx.registerReceiver(profileChangeReceiver, IntentFilter(Constants.CLASH_PROFILE_CHANGED_ACTION))
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        isObserving = false
        context?.unregisterReceiver(profileChangeReceiver)
        profileChangeReceiver = null
    }
}
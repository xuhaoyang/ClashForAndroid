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
import com.github.kr328.clash.core.event.BandwidthEvent
import com.github.kr328.clash.core.event.Event
import com.github.kr328.clash.core.event.ProcessEvent
import com.github.kr328.clash.core.event.SpeedEvent
import com.github.kr328.clash.core.model.GeneralPacket
import com.github.kr328.clash.core.model.ProxyPacket
import com.github.kr328.clash.service.Constants
import com.github.kr328.clash.service.IClashEventObserver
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

    var currentProxyName by mutableStateOf("")
        private set

    var runningTime by mutableStateOf(0L)
        private set

    var isSniMode by mutableStateOf(false)
        private set

    private var isObserving = false
    private var context: Context? = null
    private var profileChangeReceiver: BroadcastReceiver? = null
    private var startTime: Long = 0
    private var lastNetworkUpdateTime: Long = 0
    private var observer: IClashEventObserver? = null
    private val observerId = "dashboard_observer_${System.currentTimeMillis()}"

    fun setContext(context: Context) {
        this.context = context.applicationContext
    }

    fun startObserving() {
        if (isObserving) return
        isObserving = true
        observeService()
        registerProfileChangeReceiver()
        registerEventObserver()
    }

    private fun observeService() {
        viewModelScope.launch(Dispatchers.IO) {
            while (isObserving) {
                kotlinx.coroutines.delay(1000)
                ServiceProvider.service?.let { service ->
                    try {
                        val status = service.currentProcessStatus
                        val wasRunning = isRunning
                        isRunning = status == ProcessEvent.STARTED

                        if (isRunning && !wasRunning) {
                            startTime = System.currentTimeMillis()
                        }

                        if (isRunning) {
                            runningTime = System.currentTimeMillis() - startTime
                        } else {
                            runningTime = 0
                        }

                        val general = service.queryGeneral()
                        currentMode = when (general.mode) {
                            GeneralPacket.Mode.RULE -> "Rule"
                            GeneralPacket.Mode.DIRECT -> "Direct"
                            GeneralPacket.Mode.GLOBAL -> "Global"
                        }

                        val activeProfile = service.profileService.queryActiveProfile()
                        activeProfileName = activeProfile?.name ?: ""

                        if (isRunning) {
                            try {
                                val proxies = service.queryAllProxies()
                                val globalGroup = proxies?.proxies?.entries?.find {
                                    it.value.name == "GLOBAL" || it.value.type == ProxyPacket.Type.SELECT
                                }
                                if (globalGroup != null) {
                                    val selectedId = globalGroup.value.now
                                    val selectedProxy = proxies.proxies[selectedId]
                                    currentProxyName = selectedProxy?.name ?: ""
                                }
                            } catch (_: Exception) {
                            }

                            updateNetworkInfo()
                        }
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
        val sniEnabled = context.getSharedPreferences("sni_bypass", Context.MODE_PRIVATE)
            .getBoolean("sni_enabled", false)
        isSniMode = sniEnabled
        
        if (sniEnabled) {
            isRunning = true
            startTime = System.currentTimeMillis()
            return null
        }
        
        ServiceProvider.bind(context)
        return ServiceUtils.startProxyService(context)
    }

    fun stopProxy() {
        viewModelScope.launch(Dispatchers.IO) {
            context?.let { ctx ->
                try {
                    ctx.getSharedPreferences("clash", Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("is_stopping", true)
                        .apply()

                    ServiceProvider.service?.let { service ->
                        try {
                            service.stopTunDevice()
                        } catch (_: Exception) {}
                        try {
                            service.stop()
                        } catch (_: Exception) {}
                    }

                    kotlinx.coroutines.delay(500)

                    ctx.stopService(Intent(ctx, com.github.kr328.clash.service.TunService::class.java))
                    kotlinx.coroutines.delay(500)
                    ctx.stopService(Intent(ctx, com.github.kr328.clash.service.ClashService::class.java))
                    ServiceProvider.unbind()

                    ctx.getSharedPreferences("clash", Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("is_stopping", false)
                        .apply()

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

    fun forceRestartCore(context: android.content.Context) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val ctx = context.applicationContext
                ctx.stopService(Intent(ctx, com.github.kr328.clash.service.TunService::class.java))
                kotlinx.coroutines.delay(1500)
                ctx.stopService(Intent(ctx, com.github.kr328.clash.service.ClashService::class.java))
                kotlinx.coroutines.delay(1000)
                
                isRunning = false
                
                kotlinx.coroutines.delay(500)
                val intent = ServiceUtils.startProxyService(ctx)
                if (intent != null) {
                    ServiceProvider.bind(ctx)
                }
            } catch (_: Exception) {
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

    private fun updateNetworkInfo() {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastNetworkUpdateTime < 60000) return
        lastNetworkUpdateTime = currentTime

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val url = java.net.URL("https://ipapi.co/json/")
                val connection = url.openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.setRequestProperty("User-Agent", "Clash Ultra")

                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val json = kotlinx.serialization.json.Json.parseToJsonElement(response) as? kotlinx.serialization.json.JsonObject

                val ip = (json?.get("ip") as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "---"
                val countryName = (json?.get("country_name") as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "---"

                ipAddress = ip
                country = countryName
            } catch (_: Exception) {
            }
        }
    }

    private fun registerEventObserver() {
        observer = object : IClashEventObserver.Stub() {
            override fun onProcessEvent(event: ProcessEvent?) {}
            override fun onLogEvent(event: com.github.kr328.clash.core.event.LogEvent?) {}
            override fun onErrorEvent(event: com.github.kr328.clash.core.event.ErrorEvent?) {}
            override fun onProfileChanged(event: com.github.kr328.clash.core.event.ProfileChangedEvent?) {}
            override fun onProfileReloaded(event: com.github.kr328.clash.core.event.ProfileReloadEvent?) {}

            override fun onSpeedEvent(event: SpeedEvent?) {
                event?.let {
                    downloadSpeed = it.down
                    uploadSpeed = it.up
                }
            }

            override fun onBandwidthEvent(event: BandwidthEvent?) {
                event?.let {
                    downloadTotal = it.total
                    uploadTotal = 0
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.eventService?.registerEventObserver(
                    observerId,
                    observer,
                    intArrayOf(Event.EVENT_SPEED, Event.EVENT_BANDWIDTH)
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun unregisterEventObserver() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.eventService?.unregisterEventObserver(observerId)
            } catch (_: Exception) {
            }
        }
        observer = null
    }

    override fun onCleared() {
        super.onCleared()
        isObserving = false
        context?.unregisterReceiver(profileChangeReceiver)
        profileChangeReceiver = null
        unregisterEventObserver()
    }
}
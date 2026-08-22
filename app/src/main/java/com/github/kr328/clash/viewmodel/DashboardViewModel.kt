package com.github.kr328.clash.viewmodel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.kr328.clash.core.Clash
import com.github.kr328.clash.core.event.BandwidthEvent
import com.github.kr328.clash.core.event.ErrorEvent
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
    var isVpnRunning by mutableStateOf(false)
        private set

    var isCoreRunning by mutableStateOf(false)
        private set

    var isInitFailed by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf("")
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
    private var vpnStartTime: Long = 0
    private var lastNetworkUpdateTime: Long = 0
    private var observer: IClashEventObserver? = null
    private var connectionListener: ((Boolean) -> Unit)? = null
    private val observerId = "dashboard_observer_${System.currentTimeMillis()}"

    fun setContext(context: Context) {
        this.context = context.applicationContext
        loadPersistentState()
    }

    private fun loadPersistentState() {
        context?.let { ctx ->
            val prefs = ctx.getSharedPreferences("clash_dashboard", Context.MODE_PRIVATE)
            vpnStartTime = prefs.getLong("vpn_start_time", 0)
            android.util.Log.i("DashboardViewModel", "loadPersistentState: vpnStartTime=$vpnStartTime")
        }
    }

    private fun savePersistentState() {
        context?.let { ctx ->
            val prefs = ctx.getSharedPreferences("clash_dashboard", Context.MODE_PRIVATE)
            prefs.edit().putLong("vpn_start_time", vpnStartTime).apply()
        }
    }

    fun startObserving() {
        if (isObserving) return
        isObserving = true
        registerProfileChangeReceiver()
        observeServiceConnection()
        observeService()
    }

    private fun observeServiceConnection() {
        val listener: (Boolean) -> Unit = { connected ->
            if (connected) {
                viewModelScope.launch(Dispatchers.IO) {
                    syncServiceState()
                    registerEventObserver()
                }
            }
        }
        ServiceProvider.addConnectionListener(listener)
        connectionListener = listener
    }

    private fun observeService() {
        viewModelScope.launch(Dispatchers.IO) {
            while (isObserving) {
                kotlinx.coroutines.delay(1000)
                ServiceProvider.service?.let { service ->
                    try {
                        val status = service.currentProcessStatus
                        val wasCoreRunning = isCoreRunning
                        isCoreRunning = status == ProcessEvent.STARTED

                        if (isCoreRunning && !wasCoreRunning) {
                            // Clear error state when core successfully starts
                            if (isInitFailed) {
                                isInitFailed = false
                                errorMessage = ""
                            }
                        }

                        // Check if VPN service is running (TunService)
                        val vpnRunning = isVpnServiceRunning()
                        val wasVpnRunning = isVpnRunning
                        isVpnRunning = vpnRunning || isSniMode

                        if (isVpnRunning && !wasVpnRunning) {
                            if (vpnStartTime == 0L) {
                                vpnStartTime = System.currentTimeMillis()
                            }
                            savePersistentState()
                            forceUpdateNetworkInfo()
                        }

                        if (isVpnRunning) {
                            runningTime = System.currentTimeMillis() - vpnStartTime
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

                        if (isCoreRunning) {
                            try {
                                val proxies = service.queryAllProxies()
                                android.util.Log.i("DashboardViewModel", "observeService: proxies count=${proxies?.proxies?.size ?: 0}")
                                val globalGroup = proxies?.proxies?.entries?.find {
                                    it.value.name == "GLOBAL" || it.value.type == ProxyPacket.Type.SELECT
                                }
                                android.util.Log.i("DashboardViewModel", "observeService: globalGroup=${globalGroup?.value?.name}, now=${globalGroup?.value?.now}")
                                if (globalGroup != null) {
                                    val selectedId = globalGroup.value.now
                                    val selectedProxy = proxies.proxies[selectedId]
                                    currentProxyName = selectedProxy?.name ?: ""
                                    android.util.Log.i("DashboardViewModel", "observeService: currentProxyName=$currentProxyName")
                                }

                                // Check if proxies are actually loaded into core
                                if (proxies != null && proxies.proxies.isNotEmpty()) {
                                    // Proxies are loaded, clear any init failed state
                                    if (isInitFailed && activeProfile != null) {
                                        isInitFailed = false
                                        errorMessage = ""
                                    }
                                }
                            } catch (_: Exception) {
                            }

                            if (isVpnRunning) {
                                updateNetworkInfo()
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private fun isVpnServiceRunning(): Boolean {
        return try {
            val ctx = context ?: return false
            val activityManager = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            @Suppress("DEPRECATION")
            for (service in activityManager.getRunningServices(Int.MAX_VALUE)) {
                if (service.service.className == "com.github.kr328.clash.service.TunService") {
                    return true
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    fun syncServiceState() {
        viewModelScope.launch(Dispatchers.IO) {
            ServiceProvider.service?.let { service ->
                try {
                    val status = service.currentProcessStatus
                    isCoreRunning = status == ProcessEvent.STARTED
                    val vpnRunning = isVpnServiceRunning() || isSniMode
                    isVpnRunning = vpnRunning

                    if (isVpnRunning && vpnStartTime == 0L) {
                        vpnStartTime = System.currentTimeMillis() - runningTime
                        if (vpnStartTime < 0) {
                            vpnStartTime = System.currentTimeMillis()
                        }
                        savePersistentState()
                    }

                    if (isVpnRunning) {
                        runningTime = System.currentTimeMillis() - vpnStartTime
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

                    if (isCoreRunning) {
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
                    }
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
            isVpnRunning = true
            vpnStartTime = System.currentTimeMillis()
            savePersistentState()
            viewModelScope.launch(Dispatchers.IO) {
                ServiceProvider.service?.let { service ->
                    try {
                        service.setMode("Direct")
                    } catch (_: Exception) {}
                }
                applySniHosts(context)
            }
            return null
        }

        // Clear previous error state
        isInitFailed = false
        errorMessage = ""

        return ServiceUtils.startProxyService(context)
    }

    private fun applySniHosts(context: android.content.Context) {
        try {
            val preferences = context.getSharedPreferences("sni_bypass", Context.MODE_PRIVATE)
            val customHosts = preferences.getString("custom_hosts", "") ?: ""
            
            val rulesFile = context.filesDir.resolve("sni_rules.json")
            val hostsMap = mutableMapOf<String, String>()

            if (rulesFile.exists()) {
                try {
                    val json = org.json.JSONObject(rulesFile.readText())
                    val rules = json.getJSONArray("rules")
                    for (i in 0 until rules.length()) {
                        val rule = rules.getJSONObject(i)
                        val host = rule.optString("host", "")
                        val ip = rule.optString("ip", "")
                        if (host.isNotEmpty() && ip.isNotEmpty()) {
                            hostsMap[host] = ip
                        }
                    }
                } catch (_: Exception) {
                }
            }

            if (customHosts.isNotEmpty()) {
                customHosts.lines().forEach { line ->
                    if (!line.startsWith("#") && line.contains(" ")) {
                        val parts = line.split(" ", limit = 2)
                        if (parts.size == 2) {
                            hostsMap[parts[1].trim()] = parts[0].trim()
                        }
                    }
                }
            }

            Clash.instance?.let { clash ->
                clash.setHosts(hostsMap)
            }
        } catch (_: Exception) {
        }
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
                    }

                    kotlinx.coroutines.delay(500)

                    ctx.stopService(Intent(ctx, com.github.kr328.clash.service.TunService::class.java))
                    kotlinx.coroutines.delay(500)

                    ctx.getSharedPreferences("clash", Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("is_stopping", false)
                        .apply()

                    isVpnRunning = false
                    isSniMode = false
                    runningTime = 0
                    vpnStartTime = 0
                    ctx.getSharedPreferences("clash_dashboard", Context.MODE_PRIVATE)
                        .edit()
                        .remove("vpn_start_time")
                        .apply()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun setMode(mode: String) {
        android.util.Log.i("DashboardViewModel", "setMode: requested mode=$mode")
        viewModelScope.launch(Dispatchers.IO) {
            ServiceProvider.service?.let { service ->
                try {
                    service.setMode(mode)
                    currentMode = mode
                    android.util.Log.i("DashboardViewModel", "setMode: successfully set mode=$mode")
                } catch (e: Exception) {
                    android.util.Log.e("DashboardViewModel", "setMode: failed", e)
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

                isVpnRunning = false
                isCoreRunning = false
                isInitFailed = false
                errorMessage = ""
                runningTime = 0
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
        if (currentTime - lastNetworkUpdateTime < 30000) return
        lastNetworkUpdateTime = currentTime

        viewModelScope.launch(Dispatchers.IO) {
            try {
                android.util.Log.i("DashboardViewModel", "updateNetworkInfo: fetching network info...")
                val url = java.net.URL("http://ip-api.com/json/?fields=status,country,query")
                val connection = url.openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.setRequestProperty("User-Agent", "Clash Ultra")

                val response = connection.inputStream.bufferedReader().use { it.readText() }
                android.util.Log.i("DashboardViewModel", "updateNetworkInfo: response=$response")
                val json = org.json.JSONObject(response)

                if (json.optString("status") == "success") {
                    val ip = json.optString("query", "---")
                    val countryName = json.optString("country", "---")

                    ipAddress = ip
                    country = countryName
                    android.util.Log.i("DashboardViewModel", "updateNetworkInfo: ip=$ip, country=$countryName")
                }
            } catch (e: Exception) {
                android.util.Log.e("DashboardViewModel", "updateNetworkInfo: error", e)
            }
        }
    }

    private fun forceUpdateNetworkInfo() {
        lastNetworkUpdateTime = 0
        updateNetworkInfo()
    }

    private fun registerEventObserver() {
        observer = object : IClashEventObserver.Stub() {
            override fun onProcessEvent(event: ProcessEvent?) {}
            override fun onLogEvent(event: com.github.kr328.clash.core.event.LogEvent?) {}

            override fun onErrorEvent(event: ErrorEvent?) {
                event?.let { err ->
                    android.util.Log.e("DashboardViewModel", "ErrorEvent: type=${err.type}, message=${err.message}")
                    // Mark as init failed for PROFILE_LOAD and START_FAILURE
                    if (err.type == ErrorEvent.Type.PROFILE_LOAD || err.type == ErrorEvent.Type.START_FAILURE) {
                        isInitFailed = true
                        errorMessage = err.message
                        // Show toast on main thread
                        context?.let { ctx ->
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                Toast.makeText(ctx, "启动失败: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }

            override fun onProfileChanged(event: com.github.kr328.clash.core.event.ProfileChangedEvent?) {}
            override fun onProfileReloaded(event: com.github.kr328.clash.core.event.ProfileReloadEvent?) {}

            override fun onBandwidthEvent(event: BandwidthEvent?) {
                event?.let {
                    android.util.Log.i("DashboardViewModel", "onBandwidthEvent: up=${it.up}, down=${it.down}, total=${it.total}")
                    downloadTotal = it.down
                    uploadTotal = it.up
                }
            }

            override fun onSpeedEvent(event: SpeedEvent?) {
                event?.let {
                    android.util.Log.i("DashboardViewModel", "onSpeedEvent: up=${it.up}, down=${it.down}")
                    downloadSpeed = it.down
                    uploadSpeed = it.up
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
        connectionListener?.let { ServiceProvider.removeConnectionListener(it) }
        connectionListener = null
        unregisterEventObserver()
    }
}
package com.github.kr328.clash.viewmodel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.kr328.clash.core.event.BandwidthEvent
import com.github.kr328.clash.core.event.ErrorEvent
import com.github.kr328.clash.core.event.Event
import com.github.kr328.clash.core.event.LogEvent
import com.github.kr328.clash.core.event.ProcessEvent
import com.github.kr328.clash.core.event.ProfileChangedEvent
import com.github.kr328.clash.core.event.ProfileReloadEvent
import com.github.kr328.clash.core.event.SpeedEvent
import com.github.kr328.clash.core.model.GeneralPacket
import com.github.kr328.clash.core.model.ProxyPacket
import com.github.kr328.clash.service.Constants
import com.github.kr328.clash.service.IClashEventObserver
import com.github.kr328.clash.service.IClashService
import com.github.kr328.clash.service.TunService
import com.github.kr328.clash.utils.ServiceUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class DashboardViewModel : ViewModel() {
    var isVpnRunning by mutableStateOf(false)
        private set

    var isCoreRunning by mutableStateOf(false)
        private set

    var isVpnMode by mutableStateOf(true)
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

    /** Proxy group actually used by the current mode (empty in Direct mode). */
    var modeProxyGroup by mutableStateOf("")
        private set

    /** Proxy selected in [modeProxyGroup] (empty in Direct mode). */
    var modeProxyName by mutableStateOf("")
        private set

    var modeProxySelectable by mutableStateOf(false)
        private set

    var modeProxyOptions by mutableStateOf<List<String>>(emptyList())
        private set

    var pendingVpnPermission by mutableStateOf<Intent?>(null)
        private set

    var runningTime by mutableStateOf(0L)
        private set

    private var isObserving = false
    private var context: Context? = null
    private var profileChangeReceiver: BroadcastReceiver? = null
    private var vpnStartTime: Long = 0
    private var lastNetworkUpdateTime: Long = 0
    private var observer: IClashEventObserver? = null
    private var connectionListener: ((Boolean) -> Unit)? = null
    private var observerRegisteredOn: IClashService? = null
    private var lastVpnRecoveryAttemptAt = 0L
    private val observerId = "dashboard_observer"

    fun setContext(context: Context) {
        this.context = context.applicationContext
        loadPersistentState()
    }

    private fun loadPersistentState() {
        val ctx = context ?: return
        vpnStartTime = ctx.getSharedPreferences("clash_dashboard", Context.MODE_PRIVATE)
            .getLong("vpn_start_time", 0)
    }

    private fun savePersistentState() {
        val ctx = context ?: return
        ctx.getSharedPreferences("clash_dashboard", Context.MODE_PRIVATE)
            .edit().putLong("vpn_start_time", vpnStartTime).apply()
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
                    registerEventObserver()
                    syncServiceState()
                }
            } else {
                observerRegisteredOn = null
                isCoreRunning = false
                isVpnRunning = false
                runningTime = 0
            }
        }
        ServiceProvider.addConnectionListener(listener)
        connectionListener = listener
    }

    private fun observeService() {
        viewModelScope.launch(Dispatchers.IO) {
            while (isObserving) {
                delay(1000)
                runCatching { refreshState() }
            }
        }
    }

    fun syncServiceState() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { refreshState() }
        }
    }

    private suspend fun refreshState() {
        val ctx = context ?: return
        val service = ServiceProvider.service ?: return
        val status = runCatching { service.currentProcessStatus }.getOrNull() ?: ProcessEvent.STOPPED
        isCoreRunning = status == ProcessEvent.STARTED

        val vpnModeNow = ServiceUtils.isVpnMode(ctx)
        val tunActive = runCatching { service.isTunActive }.getOrDefault(false)
        val vpnInterfaceActive = TunService.isVpnRunning(ctx)
        val running = if (vpnModeNow) {
            status == ProcessEvent.STARTED && tunActive && vpnInterfaceActive
        } else {
            status == ProcessEvent.STARTED
        }
        val wasRunning = isVpnRunning
        isVpnMode = vpnModeNow
        isVpnRunning = running

        // The core can be alive while the VPN interface is gone (e.g. VPN
        // permission revoked or TunService lost). Restore the VPN instead of
        // reporting a false "running" state.
        if (vpnModeNow && status == ProcessEvent.STARTED && !tunActive &&
            System.currentTimeMillis() - lastVpnRecoveryAttemptAt > 5000L
        ) {
            lastVpnRecoveryAttemptAt = System.currentTimeMillis()
            val permissionIntent = runCatching { ServiceUtils.startProxyService(ctx) }.getOrNull()
            if (permissionIntent != null) {
                withContext(Dispatchers.Main) { pendingVpnPermission = permissionIntent }
            }
        }

        if (running) {
            if (vpnStartTime == 0L) {
                vpnStartTime = System.currentTimeMillis()
                savePersistentState()
            }
            runningTime = (System.currentTimeMillis() - vpnStartTime).coerceAtLeast(0L)
            if (!wasRunning) forceUpdateNetworkInfo()
        } else {
            runningTime = 0
            if (vpnStartTime != 0L) {
                vpnStartTime = 0
                savePersistentState()
            }
            downloadSpeed = 0
            uploadSpeed = 0
        }

        val activeProfile = runCatching { service.profileService.queryActiveProfile() }.getOrNull()
        activeProfileName = activeProfile?.name ?: ""

        if (isCoreRunning) {
            val general = runCatching { service.queryGeneral() }.getOrNull()
            if (general != null) {
                currentMode = when (general.mode) {
                    GeneralPacket.Mode.RULE -> "Rule"
                    GeneralPacket.Mode.DIRECT -> "Direct"
                    GeneralPacket.Mode.GLOBAL -> "Global"
                }
            }

            val proxies = runCatching { service.queryAllProxies() }.getOrNull()
            val group = proxies?.proxies?.values?.firstOrNull { it.name == "GLOBAL" }
                ?: proxies?.proxies?.values?.firstOrNull { it.type == ProxyPacket.Type.SELECT }
            if (proxies != null && group != null) {
                currentProxyName = proxies.proxies[group.now]?.name ?: ""
            }

            refreshModeProxies(service)

            if (running) updateNetworkInfo()
        } else {
            modeProxyGroup = ""
            modeProxyName = ""
            modeProxySelectable = false
            modeProxyOptions = emptyList()
        }
    }

    /** Reads the proxy group and selection actually used by the current mode. */
    private fun refreshModeProxies(service: IClashService) {
        val raw = runCatching { service.queryModeProxies() }.getOrNull() ?: return
        if (raw.isBlank() || raw == "{}") return
        try {
            val json = JSONObject(raw)
            modeProxyGroup = json.optString("group", "")
            modeProxyName = json.optString("proxy", "")
            modeProxySelectable = json.optBoolean("selectable", false)
            val options = json.optJSONArray("options")
            modeProxyOptions = if (options != null) {
                (0 until options.length()).mapNotNull { options.optString(it) }
            } else {
                emptyList()
            }
        } catch (_: Exception) {
        }
    }

    fun consumePendingVpnPermission() {
        pendingVpnPermission = null
    }

    fun startProxy(context: Context): Intent? {
        isInitFailed = false
        errorMessage = ""
        return ServiceUtils.startProxyService(context)
    }

    fun stopProxy() {
        val ctx = context ?: return
        viewModelScope.launch(Dispatchers.IO) {
            ServiceUtils.stopProxyService(ctx)
            delay(350)
            isVpnRunning = false
            isCoreRunning = false
            runningTime = 0
            vpnStartTime = 0
            downloadSpeed = 0
            uploadSpeed = 0
            savePersistentState()
        }
    }

    fun setMode(mode: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val service = ServiceProvider.service
            if (service == null) {
                showToast("Service is not connected")
                return@launch
            }
            try {
                service.setMode(mode)
                withContext(Dispatchers.Main) { currentMode = mode }
                refreshModeProxies(service)
            } catch (e: Exception) {
                showToast(e.message ?: "Unable to change proxy mode")
            }
        }
    }

    /** Applies a proxy selection for the group used by the current mode. */
    fun setModeProxy(group: String, proxy: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val service = ServiceProvider.service
            if (service == null) {
                showToast("Service is not connected")
                return@launch
            }
            try {
                service.setSelectProxy(group, proxy)
                withContext(Dispatchers.Main) { modeProxyName = proxy }
                refreshModeProxies(service)
            } catch (e: Exception) {
                showToast(e.message ?: "Unable to change proxy")
            }
        }
    }

    fun forceRestartCore(context: Context, onNeedPermission: (Intent) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = context.applicationContext
            try {
                ServiceUtils.stopProxyService(ctx)
                delay(700)
                val intent = ServiceUtils.startProxyService(ctx)
                if (intent != null) {
                    withContext(Dispatchers.Main) { onNeedPermission(intent) }
                } else {
                    delay(500)
                    withContext(Dispatchers.Main) { syncServiceState() }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    errorMessage = e.message ?: "Restart failed"
                    showToast(errorMessage)
                }
            }
        }
    }

    private fun registerProfileChangeReceiver() {
        val ctx = context ?: return
        profileChangeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Constants.CLASH_PROFILE_CHANGED_ACTION) {
                    viewModelScope.launch(Dispatchers.IO) {
                        val service = ServiceProvider.service ?: return@launch
                        runCatching { service.profileService.queryActiveProfile() }
                            .onSuccess { activeProfileName = it?.name ?: "" }
                        refreshModeProxies(service)
                    }
                }
            }
        }
        val filter = IntentFilter(Constants.CLASH_PROFILE_CHANGED_ACTION)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            ctx.registerReceiver(profileChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            ctx.registerReceiver(profileChangeReceiver, filter)
        }
    }

    private fun updateNetworkInfo() {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastNetworkUpdateTime < 30000) return
        lastNetworkUpdateTime = currentTime
        forceUpdateNetworkInfo()
    }

    private fun forceUpdateNetworkInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("https://ipwho.is/").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("User-Agent", "Clash Ultra")
                }
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(response)
                if (json.optBoolean("success", false)) {
                    ipAddress = json.optString("ip", "---")
                    country = json.optString("country", "---")
                }
            } catch (_: Exception) {
                // Network information is optional; keep the last known values.
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun registerEventObserver() {
        val service = ServiceProvider.service ?: return
        if (observerRegisteredOn === service) return
        val newObserver = object : IClashEventObserver.Stub() {
            override fun onProcessEvent(event: ProcessEvent?) {}
            override fun onLogEvent(event: LogEvent?) {}

            override fun onErrorEvent(event: ErrorEvent?) {
                event?.let { err ->
                    if (err.type == ErrorEvent.Type.PROFILE_LOAD || err.type == ErrorEvent.Type.START_FAILURE) {
                        isInitFailed = true
                        errorMessage = err.message
                        showToast("Startup failed: ${err.message}")
                    }
                }
            }

            override fun onProfileChanged(event: ProfileChangedEvent?) {}
            override fun onProfileReloaded(event: ProfileReloadEvent?) {
                isInitFailed = false
                errorMessage = ""
            }

            override fun onBandwidthEvent(event: BandwidthEvent?) {
                event?.let {
                    downloadTotal = it.down
                    uploadTotal = it.up
                }
            }

            override fun onSpeedEvent(event: SpeedEvent?) {
                event?.let {
                    downloadSpeed = it.down
                    uploadSpeed = it.up
                }
            }
        }
        observer = newObserver
        viewModelScope.launch(Dispatchers.IO) {
            try {
                service.eventService.registerEventObserver(
                    observerId,
                    newObserver,
                    intArrayOf(Event.EVENT_SPEED, Event.EVENT_BANDWIDTH)
                )
                observerRegisteredOn = service
            } catch (_: Exception) {
            }
        }
    }

    private fun unregisterEventObserver() {
        val service = ServiceProvider.service
        viewModelScope.launch(Dispatchers.IO) {
            try {
                service?.eventService?.unregisterEventObserver(observerId)
            } catch (_: Exception) {
            }
        }
        observerRegisteredOn = null
        observer = null
    }

    private fun showToast(message: String) {
        val ctx = context ?: return
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(ctx, message, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCleared() {
        super.onCleared()
        isObserving = false
        runCatching { context?.unregisterReceiver(profileChangeReceiver) }
        profileChangeReceiver = null
        connectionListener?.let { ServiceProvider.removeConnectionListener(it) }
        connectionListener = null
        unregisterEventObserver()
    }
}

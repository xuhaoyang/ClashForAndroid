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
import com.github.kr328.clash.callback.IUrlTestCallback
import com.github.kr328.clash.core.event.ProcessEvent
import com.github.kr328.clash.core.model.ProxyPacket
import com.github.kr328.clash.core.model.RawProxyPacket
import com.github.kr328.clash.service.Constants
import com.github.kr328.clash.utils.ServiceUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

class ProxiesViewModel : ViewModel() {
    var proxyPacket by mutableStateOf<ProxyPacket?>(null)
        private set

    var proxyGroups by mutableStateOf<List<ProxyPacket.Proxy>>(emptyList())
        private set

    var allProxies by mutableStateOf<List<ProxyPacket.Proxy>>(emptyList())
        private set

    var selectedGroupIndex by mutableStateOf(0)
        private set

    var isTesting by mutableStateOf(false)
        private set

    var proxyDelays by mutableStateOf<Map<String, Long>>(emptyMap())
        private set

    var proxyNameToInfo by mutableStateOf<Map<String, ProxyPacket.Proxy>>(emptyMap())
        private set

    var isServiceConnected by mutableStateOf(false)
        private set

    var isLoading by mutableStateOf(true)
        private set

    var profileError by mutableStateOf<String?>(null)
        private set

    private var isObserving = false
    private var context: Context? = null
    private var profileChangeReceiver: BroadcastReceiver? = null
    private var connectionListener: ((Boolean) -> Unit)? = null
    private val loadMutex = Mutex()
    @Volatile
    private var autoStartCoreRequest = 0
    @Volatile
    private var handledAutoStartRequest = 0

    fun setContext(context: Context) {
        this.context = context.applicationContext
    }

    fun loadProxies(forceRefresh: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            loadMutex.withLock {
                var request = 0
                var ensureProfileLoaded = false
                try {
                    isLoading = true
                    if (!forceRefresh) {
                        val cached = ServiceProvider.cachedProxyPacket
                        if (cached != null) {
                            android.util.Log.i("ProxiesViewModel", "Using cached proxies: ${cached.proxies.size}")
                            applyPacket(cached)
                        }
                    }

                    val service = ServiceProvider.service
                    if (service == null) {
                        android.util.Log.w("ProxiesViewModel", "Service is not connected")
                        return@withLock
                    }

                    request = autoStartCoreRequest
                    ensureProfileLoaded = request > handledAutoStartRequest
                    val active = if (ensureProfileLoaded) {
                        runCatching { service.profileService.queryActiveProfile() }.getOrNull()
                    } else {
                        null
                    }
                    if (ensureProfileLoaded && active != null &&
                        service.currentProcessStatus != ProcessEvent.STARTED
                    ) {
                        android.util.Log.i(
                            "ProxiesViewModel",
                            "Core stopped with active profile ${active.name}; starting it for the proxy page"
                        )
                        runCatching { service.start() }.onFailure { e ->
                            android.util.Log.e("ProxiesViewModel", "Unable to start core for proxy page", e)
                        }
                    }

                    android.util.Log.i("ProxiesViewModel", "Querying from service...")
                    var packet = decodeProxyPacket(service.queryProxiesJson())
                    var hasProxies = packet?.proxies?.isNotEmpty() == true
                    val waitForProfile = ensureProfileLoaded && active != null && !hasProxies

                    if (waitForProfile) {
                        val deadline = android.os.SystemClock.uptimeMillis() + 12_000L
                        while (android.os.SystemClock.uptimeMillis() < deadline) {
                            val error = runCatching { service.lastProfileError }.getOrNull()
                            if (!error.isNullOrBlank()) {
                                profileError = error
                                break
                            }
                            delay(200)
                            packet = decodeProxyPacket(service.queryProxiesJson())
                            if (packet?.proxies?.isNotEmpty() == true) {
                                hasProxies = true
                                break
                            }
                        }
                    }

                    if (hasProxies) {
                        val loaded = packet!!
                        ServiceProvider.cachedProxyPacket = loaded
                        profileError = null
                        applyPacket(loaded)
                        android.util.Log.i("ProxiesViewModel", "Loaded ${loaded.proxies.size} proxies")
                    } else if (!waitForProfile && packet != null) {
                        // No profile-loading attempt in progress. Keep the normal
                        // behaviour of reflecting an empty/default core config.
                        applyPacket(packet)
                    } else {
                        android.util.Log.w("ProxiesViewModel", "No proxies available after waiting for profile load")
                    }
                } catch (e: Exception) {
                    android.util.Log.e("ProxiesViewModel", "Failed to load proxies", e)
                } finally {
                    if (ensureProfileLoaded) handledAutoStartRequest = request
                    isLoading = false
                }
            }
        }
    }

    private fun decodeProxyPacket(jsonStr: String): ProxyPacket? {
        if (jsonStr.isEmpty() || jsonStr == "{}") {
            android.util.Log.w("ProxiesViewModel", "queryProxiesJson returned empty or {}")
            return null
        }
        return try {
            ProxyPacket.fromRawProxy(Json.decodeFromString<RawProxyPacket>(jsonStr))
        } catch (e: Exception) {
            android.util.Log.e("ProxiesViewModel", "Invalid proxy packet from service", e)
            null
        }
    }

    private fun applyPacket(packet: ProxyPacket) {
        proxyPacket = packet
        proxyGroups = packet.proxies.values.filter { it.type.isGroupType() }.toList()
        allProxies = packet.proxies.values.toList()
        proxyNameToInfo = packet.proxies.values.associateBy { it.name }
    }

    /** Refresh on tab re-entry so it never stays on a pre-import snapshot. */
    fun refresh() {
        autoStartCoreRequest += 1
        viewModelScope.launch(Dispatchers.IO) {
            syncLastProfileError()
        }
        loadProxies(true)
    }

    private fun syncLastProfileError() {
        val service = ServiceProvider.service ?: return
        val error = runCatching { service.lastProfileError }.getOrNull()
        if (!error.isNullOrBlank()) {
            profileError = error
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
            isServiceConnected = connected
            if (connected) {
                syncLastProfileError()
                ServiceProvider.cachedProxyPacket = null
                viewModelScope.launch(Dispatchers.IO) {
                    loadProxies(true)
                }
            }
        }
        ServiceProvider.addConnectionListener(listener)
        connectionListener = listener
        isServiceConnected = ServiceProvider.isConnected
    }

    private fun observeService() {
        viewModelScope.launch(Dispatchers.IO) {
            if (ServiceProvider.isConnected) {
                loadProxies(true)
            }
            while (isObserving) {
                kotlinx.coroutines.delay(30000)
                if (ServiceProvider.isConnected) {
                    val currentDelays = proxyDelays
                    loadProxies()
                    proxyDelays = currentDelays
                }
            }
        }
    }

    private fun registerProfileChangeReceiver() {
        context?.let { ctx ->
            profileChangeReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    when (intent?.action) {
                        Constants.CLASH_PROFILE_CHANGED_ACTION -> {
                            profileError = null
                            ServiceProvider.cachedProxyPacket = null
                            loadProxies(true)
                        }
                        Constants.CLASH_PROFILE_ERROR_ACTION -> {
                            profileError = intent.getStringExtra(Constants.CLASH_PROFILE_ERROR_MESSAGE)
                                ?: "Failed to load profile"
                            isLoading = false
                        }
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(Constants.CLASH_PROFILE_CHANGED_ACTION)
                addAction(Constants.CLASH_PROFILE_ERROR_ACTION)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(profileChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                ctx.registerReceiver(profileChangeReceiver, filter)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        isObserving = false
        context?.unregisterReceiver(profileChangeReceiver)
        profileChangeReceiver = null
        connectionListener?.let { ServiceProvider.removeConnectionListener(it) }
        connectionListener = null
    }

    fun selectGroup(index: Int) {
        selectedGroupIndex = index
    }

    fun selectProxy(groupName: String, proxyName: String) {
        android.util.Log.i("ProxiesViewModel", "selectProxy called: group=$groupName, proxy=$proxyName")

        val proxyId = proxyPacket?.proxies?.entries?.find { it.value.name == proxyName }?.key

        if (proxyId != null) {
            val updatedGroups = proxyGroups.map { group ->
                if (group.name == groupName) {
                    group.copy(now = proxyId)
                } else {
                    group
                }
            }
            proxyGroups = updatedGroups

            proxyPacket?.let { packet ->
                val updatedProxies = packet.proxies.toMutableMap()
                val groupEntry = updatedProxies.entries.find { it.value.name == groupName }
                if (groupEntry != null) {
                    updatedProxies[groupEntry.key] = groupEntry.value.copy(now = proxyId)
                    ServiceProvider.cachedProxyPacket = packet.copy(proxies = updatedProxies)
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (ServiceProvider.isConnected) {
                    android.util.Log.i("ProxiesViewModel", "Service is connected, calling setSelectProxy")
                    ServiceProvider.service?.let { service ->
                        service.setSelectProxy(groupName, proxyName)
                        android.util.Log.i("ProxiesViewModel", "setSelectProxy succeeded")
                    } ?: android.util.Log.w("ProxiesViewModel", "Service is null")
                } else {
                    android.util.Log.w("ProxiesViewModel", "Service is not connected")
                    showToast("服务未连接，无法选择代理")
                }
            } catch (e: Exception) {
                android.util.Log.e("ProxiesViewModel", "selectProxy failed", e)
                showToast("选择代理失败: ${e.message}")
            }
        }
    }

    fun testUrl(proxies: List<String>) {
        if (isTesting) return
        val filteredProxies = proxies.filter {
            it != "DIRECT" && it != "REJECT" && it != "PASS" &&
                    it != "REJECT-DROP" && it != "COMPATIBLE" &&
                    !it.startsWith("pre_")
        }
        if (filteredProxies.isEmpty()) {
            showToast("没有可测试的代理")
            return
        }
        isTesting = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                android.util.Log.i("ProxiesViewModel", "Starting URL test for ${filteredProxies.size} proxies (filtered from ${proxies.size})")

                if (!ServiceProvider.isConnected) {
                    val msg = "无法连接到核心服务"
                    android.util.Log.e("ProxiesViewModel", "URL test failed: $msg")
                    showToast("延迟测试失败: $msg")
                    isTesting = false
                    return@launch
                }

                ServiceProvider.service?.let { service ->
                    // Check if core is running, if not try to start it
                    val status = service.currentProcessStatus
                    android.util.Log.i("ProxiesViewModel", "Core status: $status")
                    if (status != ProcessEvent.STARTED) {
                        android.util.Log.i("ProxiesViewModel", "Core not running, attempting to start")
                        try {
                            service.start()
                            // Wait for core to start
                            var waitCount = 0
                            while (waitCount < 30) {
                                kotlinx.coroutines.delay(500)
                                val newStatus = service.currentProcessStatus
                                if (newStatus == ProcessEvent.STARTED) {
                                    android.util.Log.i("ProxiesViewModel", "Core started successfully")
                                    break
                                }
                                waitCount++
                            }
                            // Wait a bit more for profile to load
                            kotlinx.coroutines.delay(3000)
                        } catch (e: Exception) {
                            android.util.Log.e("ProxiesViewModel", "Failed to start core for URL test", e)
                            showToast("延迟测试失败: 无法启动核心 - ${e.message}")
                            isTesting = false
                            return@launch
                        }
                    }

                    // Verify proxies are loaded
                    val jsonStr = service.queryProxiesJson()
                    if (jsonStr.isEmpty() || jsonStr == "{}") {
                        val msg = "核心未加载任何代理配置"
                        android.util.Log.e("ProxiesViewModel", "URL test failed: $msg")
                        showToast("延迟测试失败: $msg")
                        isTesting = false
                        return@launch
                    }

                    val latch = java.util.concurrent.CountDownLatch(filteredProxies.size)
                    val results = mutableMapOf<String, Long>()
                    var hasResult = false

                    service.startUrlTest(filteredProxies.toTypedArray(), object : IUrlTestCallback.Stub() {
                        override fun onResult(proxy: String, delay: Long) {
                            hasResult = true
                            results[proxy] = delay
                            val newDelays = proxyDelays.toMutableMap()
                            newDelays[proxy] = delay
                            proxyDelays = newDelays
                            android.util.Log.i("ProxiesViewModel", "URL test result: $proxy = ${delay}ms")
                            latch.countDown()
                        }
                    })

                    // Wait with timeout
                    val completed = latch.await(60, java.util.concurrent.TimeUnit.SECONDS)

                    if (!hasResult) {
                        val msg = if (!completed) "延迟测试超时（60秒）" else "延迟测试无结果返回"
                        android.util.Log.e("ProxiesViewModel", "URL test failed: $msg")
                        showToast("延迟测试失败: $msg")
                    } else if (!completed) {
                        android.util.Log.w("ProxiesViewModel", "URL test partially completed")
                        showToast("延迟测试部分完成（超时）")
                    } else {
                        // Report failed proxies (delay <= 0 means failed)
                        val failedProxies = results.filter { it.value <= 0 }.keys
                        if (failedProxies.isNotEmpty()) {
                            android.util.Log.w("ProxiesViewModel", "URL test failed for proxies: $failedProxies")
                            showToast("部分代理测试失败: ${failedProxies.size}/${filteredProxies.size} 个节点不可用")
                        }
                    }
                } ?: run {
                    val msg = "服务不可用"
                    android.util.Log.e("ProxiesViewModel", "URL test failed: $msg")
                    showToast("延迟测试失败: $msg")
                }
            } catch (e: Exception) {
                android.util.Log.e("ProxiesViewModel", "URL test failed", e)
                showToast("延迟测试失败: ${e.message}")
            }
            isTesting = false
        }
    }

    private fun showToast(message: String) {
        context?.let { ctx ->
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Toast.makeText(ctx, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun getProxyNameById(id: Int): String {
        return proxyPacket?.proxies?.get(id)?.name ?: "Unknown"
    }

    fun getProxyByName(name: String): ProxyPacket.Proxy? {
        return proxyNameToInfo[name]
    }

    fun getProxyDelay(name: String): Long {
        return proxyDelays[name] ?: 0L
    }
}

fun ProxyPacket.Type.isGroupType(): Boolean {
    return this == ProxyPacket.Type.SELECT ||
            this == ProxyPacket.Type.URL_TEST ||
            this == ProxyPacket.Type.FALLBACK ||
            this == ProxyPacket.Type.LOAD_BALANCE ||
            this == ProxyPacket.Type.RELAY
}

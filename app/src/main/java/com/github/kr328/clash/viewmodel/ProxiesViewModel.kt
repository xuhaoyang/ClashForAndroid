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
import com.github.kr328.clash.callback.IUrlTestCallback
import com.github.kr328.clash.core.model.ProxyPacket
import com.github.kr328.clash.core.model.RawProxyPacket
import com.github.kr328.clash.service.Constants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

    private var isObserving = false
    private var context: Context? = null
    private var profileChangeReceiver: BroadcastReceiver? = null

    fun setContext(context: Context) {
        this.context = context.applicationContext
    }

    fun loadProxies() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val cached = ServiceProvider.cachedProxyPacket
                if (cached != null) {
                    android.util.Log.i("ProxiesViewModel", "Using cached proxies: ${cached.proxies.size}")
                    proxyPacket = cached
                    proxyGroups = cached.proxies.values.filter { it.type.isGroupType() }.toList()
                    allProxies = cached.proxies.values.toList()
                    proxyNameToInfo = cached.proxies.values.associateBy { it.name }
                    return@launch
                }

                android.util.Log.i("ProxiesViewModel", "No cached proxies, querying from service...")
                ServiceProvider.service?.let { service ->
                    val jsonStr = service.queryProxiesJson()
                    android.util.Log.i("ProxiesViewModel", "queryProxiesJson result: ${jsonStr.take(200)}")
                    if (jsonStr.isNotEmpty() && jsonStr != "{}") {
                        val rawPacket = Json.decodeFromString<RawProxyPacket>(jsonStr)
                        val packet = ProxyPacket.fromRawProxy(rawPacket)
                        ServiceProvider.cachedProxyPacket = packet
                        proxyPacket = packet
                        proxyGroups = packet.proxies.values.filter { it.type.isGroupType() }.toList()
                        allProxies = packet.proxies.values.toList()
                        proxyNameToInfo = packet.proxies.values.associateBy { it.name }
                        android.util.Log.i("ProxiesViewModel", "Loaded ${packet.proxies.size} proxies")
                    } else {
                        android.util.Log.w("ProxiesViewModel", "queryProxiesJson returned empty or {}")
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("ProxiesViewModel", "Failed to load proxies", e)
            }
        }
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
                kotlinx.coroutines.delay(3000)
                if (ServiceProvider.isConnected) {
                    loadProxies()
                }
            }
        }
    }

    private fun registerProfileChangeReceiver() {
        context?.let { ctx ->
            profileChangeReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == Constants.CLASH_PROFILE_CHANGED_ACTION) {
                        loadProxies()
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

    fun selectGroup(index: Int) {
        selectedGroupIndex = index
    }

    fun selectProxy(groupName: String, proxyName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.let { service ->
                    service.setSelectProxy(groupName, proxyName)
                    loadProxies()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun testUrl(proxies: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            isTesting = true
            try {
                ServiceProvider.service?.let { service ->
                    service.startUrlTest(proxies.toTypedArray(), object : IUrlTestCallback.Stub() {
                        override fun onResult(proxy: String, delay: Long) {
                            val newDelays = proxyDelays.toMutableMap()
                            newDelays[proxy] = delay
                            proxyDelays = newDelays
                        }
                    })
                }
            } catch (_: Exception) {
            }
            isTesting = false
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
            this == ProxyPacket.Type.UNKNOWN
}
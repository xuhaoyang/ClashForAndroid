package com.github.kr328.clash.viewmodel

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.kr328.clash.Constants
import com.github.kr328.clash.core.model.ProxyPacket
import com.github.kr328.clash.core.model.RawProxyPacket
import com.github.kr328.clash.service.data.ClashProfileEntity
import com.github.kr328.clash.utils.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import android.util.Log

class ProfilesViewModel : ViewModel() {
    var profiles by mutableStateOf<List<ClashProfileEntity>>(emptyList())
        private set

    var activeProfile by mutableStateOf<ClashProfileEntity?>(null)
        private set

    var isLoading by mutableStateOf(false)
        private set

    var isServiceConnected by mutableStateOf(false)
        private set

    var importStatus by mutableStateOf<ImportStatus>(ImportStatus.Idle)
        private set

    var importMessage by mutableStateOf("")
        private set

    private var isObserving = false

    sealed class ImportStatus {
        object Idle : ImportStatus()
        object Importing : ImportStatus()
        object Success : ImportStatus()
        object Error : ImportStatus()
    }

    fun startObserving() {
        if (isObserving) return
        isObserving = true
        observeServiceConnection()
    }

    private fun observeServiceConnection() {
        viewModelScope.launch {
            while (isObserving) {
                val connected = ServiceProvider.isConnected
                if (connected != isServiceConnected) {
                    isServiceConnected = connected
                    if (connected) {
                        loadProfiles()
                    }
                }
                kotlinx.coroutines.delay(500)
            }
        }
    }

    fun loadProfiles() {
        viewModelScope.launch(Dispatchers.IO) {
            isLoading = true
            try {
                ServiceProvider.service?.let { service ->
                    val profileService = service.profileService
                    profiles = profileService.queryProfiles().toList()
                    activeProfile = profiles.find { it.active }
                }
            } catch (_: Exception) {
            }
            isLoading = false
        }
    }

    fun selectProfile(profile: ClashProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.let { service ->
                    val profileService = service.profileService
                    profileService.setActiveProfile(profile.id)
                    activeProfile = profile
                    loadProfiles()

                    Log.i("ProfilesViewModel", "Selected profile: ${profile.name}, starting proxy query...")

                    for (i in 1..5) {
                        kotlinx.coroutines.delay(500)

                        try {
                            val jsonStr = service.queryProxiesJson()
                            Log.i("ProfilesViewModel", "Attempt $i: queryProxiesJson result length: ${jsonStr.length}")
                            Log.i("ProfilesViewModel", "Attempt $i: queryProxiesJson result: ${jsonStr.take(300)}")
                            
                            if (jsonStr.isNotEmpty() && jsonStr != "{}") {
                                try {
                                    val rawPacket = Json.decodeFromString<RawProxyPacket>(jsonStr)
                                    Log.i("ProfilesViewModel", "Attempt $i: RawPacket mode=${rawPacket.mode}, proxies count=${rawPacket.proxies.size}")
                                    
                                    if (rawPacket.proxies.isNotEmpty()) {
                                        val firstKey = rawPacket.proxies.keys.first()
                                        val firstProxy = rawPacket.proxies[firstKey]
                                        Log.i("ProfilesViewModel", "Attempt $i: First proxy - type=${firstProxy?.type}, all=${firstProxy?.all}, now=${firstProxy?.now}")
                                    }
                                    
                                    val packet = ProxyPacket.fromRawProxy(rawPacket)
                                    Log.i("ProfilesViewModel", "Attempt $i: ProxyPacket mode=${packet.mode}, proxies count=${packet.proxies.size}")
                                    
                                    if (packet.proxies.isNotEmpty()) {
                                        ServiceProvider.cachedProxyPacket = packet
                                        Log.i("ProfilesViewModel", "Successfully loaded ${packet.proxies.size} proxies and cached")
                                        break
                                    } else {
                                        Log.w("ProfilesViewModel", "Attempt $i: proxy list is empty after conversion")
                                    }
                                } catch (decodeEx: Exception) {
                                    Log.e("ProfilesViewModel", "Attempt $i: Failed to decode proxies JSON", decodeEx)
                                }
                            } else {
                                Log.w("ProfilesViewModel", "Attempt $i: queryProxiesJson returned empty or {}")
                            }
                        } catch (e: Exception) {
                            Log.e("ProfilesViewModel", "Attempt $i: Failed to load proxies", e)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun removeProfile(profile: ClashProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.let { service ->
                    val profileService = service.profileService
                    profileService.removeProfile(profile.id)
                    File(profile.file).delete()
                    loadProfiles()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun refreshProfile(context: Context, profile: ClashProfileEntity) {
        if (!ClashProfileEntity.isUrlToken(profile.token)) {
            Log.w("ProfilesViewModel", "Cannot refresh file-based profile")
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val httpPort = try {
                    ServiceProvider.service?.queryGeneral()?.ports?.randomHttp ?: 0
                } catch (_: Exception) {
                    0
                }

                val url = ClashProfileEntity.getUrl(profile.token)
                val urlObj = URL(url)
                connection = if (httpPort > 0) {
                    urlObj.openConnection(
                        Proxy(
                            Proxy.Type.HTTP,
                            InetSocketAddress.createUnresolved("127.0.0.1", httpPort)
                        )
                    ) as HttpURLConnection
                } else {
                    urlObj.openConnection() as HttpURLConnection
                }

                connection.apply {
                    connectTimeout = DEFAULT_TIMEOUT
                    readTimeout = DEFAULT_TIMEOUT
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "clash-verge/v1.5.11")
                    setRequestProperty("Accept", "*/*")
                    connect()
                }

                val responseCode = connection.responseCode
                if (responseCode !in 200..299) {
                    throw Exception("HTTP error: $responseCode")
                }

                var subscriptionInfo = parseSubscriptionHeader(connection.getHeaderField("subscription-userinfo"))

                val data = connection.inputStream.use { it.readBytes() }

                if (data.isEmpty()) {
                    throw Exception("Empty response")
                }

                val content = String(data, Charsets.UTF_8)
                if (!isValidClashConfig(content)) {
                    throw Exception("Invalid config: not a valid YAML config")
                }

                if (subscriptionInfo.expireTime == 0L && subscriptionInfo.totalTraffic == 0L) {
                    val yamlInfo = ClashProfileEntity.parseSubscriptionInfo(content)
                    if (yamlInfo.expireTime > 0 || yamlInfo.usedTraffic > 0 || yamlInfo.totalTraffic > 0) {
                        subscriptionInfo = ClashProfileEntity.SubscriptionInfo(
                            expireTime = yamlInfo.expireTime,
                            usedTraffic = yamlInfo.usedTraffic,
                            totalTraffic = yamlInfo.totalTraffic
                        )
                    }
                }

                FileOutputStream(File(profile.file)).use { it.write(data) }

                val service = ServiceProvider.service
                    ?: throw Exception("Service not connected")

                service.profileService.updateProfileSubscriptionInfo(
                    profile.id,
                    subscriptionInfo.expireTime,
                    subscriptionInfo.usedTraffic,
                    subscriptionInfo.totalTraffic,
                    System.currentTimeMillis()
                )

                loadProfiles()
            } catch (e: Exception) {
                Log.e("ProfilesViewModel", "Failed to refresh profile", e)
            } finally {
                connection?.disconnect()
            }
        }
    }

    fun updateProfileName(id: Int, newName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.let { service ->
                    val profileService = service.profileService
                    profileService.updateProfile(id, newName)
                    loadProfiles()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun updateProfileToken(id: Int, newToken: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.let { service ->
                    val profileService = service.profileService
                    profileService.updateProfileToken(id, newToken)
                    loadProfiles()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun parseSubscriptionHeader(header: String?): ClashProfileEntity.SubscriptionInfo {
        var expireTime: Long = 0
        var usedTraffic: Long = 0
        var totalTraffic: Long = 0

        if (!header.isNullOrBlank()) {
            try {
                val pairs = header.split(";")
                for (pair in pairs) {
                    val trimmed = pair.trim()
                    if (trimmed.startsWith("expire=")) {
                        expireTime = trimmed.substring("expire=".length).toLongOrNull() ?: 0
                    } else if (trimmed.startsWith("download=")) {
                        usedTraffic = trimmed.substring("download=".length).toLongOrNull() ?: 0
                    } else if (trimmed.startsWith("upload=")) {
                        usedTraffic += trimmed.substring("upload=".length).toLongOrNull() ?: 0
                    } else if (trimmed.startsWith("total=")) {
                        totalTraffic = trimmed.substring("total=".length).toLongOrNull() ?: 0
                    } else if (trimmed.startsWith("traffic=")) {
                        totalTraffic = trimmed.substring("traffic=".length).toLongOrNull() ?: 0
                    }
                }
                Log.i("ProfilesViewModel", "Parsed subscription header - expireTime: $expireTime, usedTraffic: $usedTraffic, totalTraffic: $totalTraffic")
            } catch (e: Exception) {
                Log.w("ProfilesViewModel", "Failed to parse subscription header", e)
            }
        }

        return ClashProfileEntity.SubscriptionInfo(expireTime, usedTraffic, totalTraffic)
    }

    fun importFromUrl(context: Context, name: String, url: String) {
        if (name.isBlank() || url.isBlank()) {
            importStatus = ImportStatus.Error
            importMessage = "Name and URL cannot be empty"
            return
        }

        importStatus = ImportStatus.Importing
        viewModelScope.launch(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val httpPort = try {
                    ServiceProvider.service?.queryGeneral()?.ports?.randomHttp ?: 0
                } catch (_: Exception) {
                    0
                }

                val urlObj = URL(url)
                connection = if (httpPort > 0) {
                    urlObj.openConnection(
                        Proxy(
                            Proxy.Type.HTTP,
                            InetSocketAddress.createUnresolved("127.0.0.1", httpPort)
                        )
                    ) as HttpURLConnection
                } else {
                    urlObj.openConnection() as HttpURLConnection
                }

                connection.apply {
                    connectTimeout = DEFAULT_TIMEOUT
                    readTimeout = DEFAULT_TIMEOUT
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "clash-verge/v1.5.11")
                    setRequestProperty("Accept", "*/*")
                    connect()
                }

                val responseCode = connection.responseCode
                if (responseCode !in 200..299) {
                    throw Exception("HTTP error: $responseCode")
                }

                var subscriptionInfo = parseSubscriptionHeader(connection.getHeaderField("subscription-userinfo"))

                val data = connection.inputStream.use { it.readBytes() }

                if (data.isEmpty()) {
                    throw Exception("Empty response")
                }

                val content = String(data, Charsets.UTF_8)
                if (!isValidClashConfig(content)) {
                    throw Exception("Invalid config: not a valid YAML config")
                }

                if (subscriptionInfo.expireTime == 0L && subscriptionInfo.totalTraffic == 0L) {
                    val yamlInfo = ClashProfileEntity.parseSubscriptionInfo(content)
                    if (yamlInfo.expireTime > 0 || yamlInfo.usedTraffic > 0 || yamlInfo.totalTraffic > 0) {
                        subscriptionInfo = ClashProfileEntity.SubscriptionInfo(
                            expireTime = yamlInfo.expireTime,
                            usedTraffic = yamlInfo.usedTraffic,
                            totalTraffic = yamlInfo.totalTraffic
                        )
                    }
                }

                val profilesDir = context.filesDir.resolve(Constants.PROFILES_DIR)
                if (!profilesDir.exists()) {
                    profilesDir.mkdirs()
                }
                val cache = FileUtils.generateRandomFile(profilesDir, ".yaml")

                FileOutputStream(cache).use { it.write(data) }

                val service = ServiceProvider.service
                    ?: throw Exception("Service not connected")

                service.profileService.addProfile(
                    ClashProfileEntity(
                        name = name,
                        token = ClashProfileEntity.urlToken(url),
                        file = cache.absolutePath,
                        active = false,
                        lastUpdate = System.currentTimeMillis(),
                        expireTime = subscriptionInfo.expireTime,
                        usedTraffic = subscriptionInfo.usedTraffic,
                        totalTraffic = subscriptionInfo.totalTraffic
                    )
                )

                withContext(Dispatchers.Main) {
                    importStatus = ImportStatus.Success
                    loadProfiles()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    importStatus = ImportStatus.Error
                    importMessage = e.message ?: "Unknown error"
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    fun importFromFile(context: Context, name: String, uri: Uri) {
        if (name.isBlank()) {
            importStatus = ImportStatus.Error
            importMessage = "Name cannot be empty"
            return
        }

        importStatus = ImportStatus.Importing
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val data = context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes()
                } ?: throw NullPointerException("Unable to open config file")

                val content = String(data, Charsets.UTF_8)
                if (!isValidClashConfig(content)) {
                    throw Exception("Invalid config: not a valid YAML config")
                }

                val profilesDir = context.filesDir.resolve(Constants.PROFILES_DIR)
                if (!profilesDir.exists()) {
                    profilesDir.mkdirs()
                }
                val cache = FileUtils.generateRandomFile(profilesDir, ".yaml")

                FileOutputStream(cache).use { it.write(data) }

                val subscriptionInfo = ClashProfileEntity.parseSubscriptionInfo(content)

                val service = ServiceProvider.service
                    ?: throw Exception("Service not connected")

                service.profileService.addProfile(
                    ClashProfileEntity(
                        name = name,
                        token = ClashProfileEntity.fileToken(uri.toString()),
                        file = cache.absolutePath,
                        active = false,
                        lastUpdate = System.currentTimeMillis(),
                        expireTime = subscriptionInfo.expireTime,
                        usedTraffic = subscriptionInfo.usedTraffic,
                        totalTraffic = subscriptionInfo.totalTraffic
                    )
                )

                withContext(Dispatchers.Main) {
                    importStatus = ImportStatus.Success
                    loadProfiles()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    importStatus = ImportStatus.Error
                    importMessage = e.message ?: "Unknown error"
                }
            }
        }
    }

    fun resetImportStatus() {
        importStatus = ImportStatus.Idle
        importMessage = ""
    }

    companion object {
        const val DEFAULT_TIMEOUT = 30 * 1000

        fun isValidClashConfig(content: String): Boolean {
            val trimmed = content.trim()
            if (trimmed.isEmpty()) return false
            if (!trimmed.contains(":")) return false
            val clashKeywords = listOf(
                "proxies", "proxy-groups", "rules", "port", "socks-port",
                "mixed-port", "dns", "Proxy", "Proxy Group", "Rule"
            )
            return clashKeywords.any { keyword ->
                content.contains(keyword, ignoreCase = true)
            }
        }
    }
}
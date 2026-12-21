package com.github.kr328.clash.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.kr328.clash.Constants
import com.github.kr328.clash.service.IClashService
import com.github.kr328.clash.service.data.ClashProfileEntity
import com.github.kr328.clash.utils.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

class ProfilesViewModel : ViewModel() {
    var profiles by mutableStateOf<List<ClashProfileEntity>>(emptyList())
        private set

    var activeProfile by mutableStateOf<ClashProfileEntity?>(null)
        private set

    var isLoading by mutableStateOf(false)
        private set

    var isServiceConnected by mutableStateOf(false)
        private set

    var refreshingProfileId by mutableStateOf<Int?>(null)
        private set

    var importStatus by mutableStateOf<ImportStatus>(ImportStatus.Idle)
        private set

    var importMessage by mutableStateOf("")
        private set

    var noticeMessage by mutableStateOf<String?>(null)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    private var isObserving = false
    private var connectionListener: ((Boolean) -> Unit)? = null

    sealed class ImportStatus {
        data object Idle : ImportStatus()
        data object Importing : ImportStatus()
        data object Success : ImportStatus()
        data object Error : ImportStatus()
    }

    fun startObserving() {
        if (isObserving) return
        isObserving = true
        val listener: (Boolean) -> Unit = { connected ->
            isServiceConnected = connected
            if (connected) loadProfiles()
        }
        connectionListener = listener
        ServiceProvider.addConnectionListener(listener)
        isServiceConnected = ServiceProvider.isConnected
        if (ServiceProvider.isConnected) loadProfiles()
    }

    fun loadProfiles() {
        viewModelScope.launch(Dispatchers.IO) {
            isLoading = true
            try {
                ServiceProvider.service?.let { service ->
                    val loaded = service.profileService.queryProfiles().toList()
                    withContext(Dispatchers.Main) {
                        profiles = loaded
                        activeProfile = loaded.firstOrNull { it.active }
                        errorMessage = null
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { errorMessage = e.message ?: "Unable to load profiles" }
            } finally {
                isLoading = false
            }
        }
    }

    fun selectProfile(profile: ClashProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val service = ServiceProvider.service ?: error("Service is not connected")
                service.profileService.setActiveProfile(profile.id)
                ServiceProvider.cachedProxyPacket = null
                loadProfiles()
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { errorMessage = e.message ?: "Unable to activate profile" }
            }
        }
    }

    fun removeProfile(profile: ClashProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val service = ServiceProvider.service ?: error("Service is not connected")
                service.profileService.removeProfile(profile.id)
                File(profile.file).delete()
                if (ServiceProvider.cachedProxyPacket == null) {
                    // Nothing to invalidate; the service reloads the active config.
                }
                loadProfiles()
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { errorMessage = e.message ?: "Unable to remove profile" }
            }
        }
    }

    private fun openSubscription(connection: HttpURLConnection) {
        connection.apply {
            connectTimeout = DEFAULT_TIMEOUT
            readTimeout = DEFAULT_TIMEOUT
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "clash-verge/v1.5.11")
            setRequestProperty("Accept", "*/*")
            connect()
        }
    }

    private fun localProxyPort(): Int {
        return try {
            ServiceProvider.service?.queryGeneral()?.ports?.randomHttp ?: 0
        } catch (_: Exception) {
            0
        }
    }

    private fun openUrl(url: String, httpPort: Int): HttpURLConnection {
        val urlObj = URL(url)
        val protocol = urlObj.protocol.lowercase()
        require(protocol == "http" || protocol == "https") { "Only http and https URLs are supported" }
        return if (httpPort > 0) {
            urlObj.openConnection(
                Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("127.0.0.1", httpPort))
            ) as HttpURLConnection
        } else {
            urlObj.openConnection() as HttpURLConnection
        }
    }

    private fun downloadProfile(url: String): DownloadedProfile {
        var connection: HttpURLConnection? = null
        try {
            connection = openUrl(url, localProxyPort())
            openSubscription(connection)
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw Exception("HTTP error: $responseCode")

            var info = parseSubscriptionHeader(connection.getHeaderField("subscription-userinfo"))
            val data = connection.inputStream.use { it.readBytes() }
            if (data.isEmpty()) throw Exception("Empty response")

            val content = String(data, Charsets.UTF_8)
            if (!isValidClashConfig(content)) throw Exception("Invalid config: not a valid Clash YAML config")

            if (info.expireTime == 0L && info.totalTraffic == 0L) {
                val yamlInfo = ClashProfileEntity.parseSubscriptionInfo(content)
                if (yamlInfo.expireTime > 0 || yamlInfo.usedTraffic > 0 || yamlInfo.totalTraffic > 0) {
                    info = ClashProfileEntity.SubscriptionInfo(
                        expireTime = yamlInfo.expireTime,
                        usedTraffic = yamlInfo.usedTraffic,
                        totalTraffic = yamlInfo.totalTraffic
                    )
                }
            }
            return DownloadedProfile(data, info)
        } finally {
            connection?.disconnect()
        }
    }

    fun refreshProfile(context: Context, profile: ClashProfileEntity) {
        if (!ClashProfileEntity.isUrlToken(profile.token)) {
            noticeMessage = "This profile is local and cannot be refreshed from a URL"
            return
        }
        if (refreshingProfileId != null) return
        refreshingProfileId = profile.id
        viewModelScope.launch(Dispatchers.IO) {
            var candidate: File? = null
            try {
                val downloaded = downloadProfile(ClashProfileEntity.getUrl(profile.token))
                val service = ServiceProvider.service ?: error("Service is not connected")
                val target = File(profile.file)
                candidate = writeValidationCandidate(service, target, downloaded.data)
                writeAtomically(target, downloaded.data)
                service.profileService.updateProfileSubscriptionInfo(
                    profile.id,
                    downloaded.info.expireTime,
                    downloaded.info.usedTraffic,
                    downloaded.info.totalTraffic,
                    System.currentTimeMillis()
                )
                loadProfiles()
                noticeMessage = "Profile updated"
            } catch (e: Exception) {
                Log.e("ProfilesViewModel", "Failed to refresh profile", e)
                errorMessage = e.message ?: "Unable to refresh profile"
            } finally {
                candidate?.delete()
                refreshingProfileId = null
            }
        }
    }

    fun updateProfileName(id: Int, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            errorMessage = "Name cannot be empty"
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val service = ServiceProvider.service ?: error("Service is not connected")
                service.profileService.updateProfile(id, trimmed)
                loadProfiles()
                noticeMessage = "Profile renamed"
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { errorMessage = e.message ?: "Unable to rename profile" }
            }
        }
    }

    fun updateProfileUrl(context: Context, profile: ClashProfileEntity, newUrl: String) {
        val trimmed = newUrl.trim()
        try {
            val parsed = URL(trimmed)
            if (parsed.protocol.lowercase() !in listOf("http", "https")) {
                throw IllegalArgumentException("Only http and https URLs are supported")
            }
        } catch (e: Exception) {
            errorMessage = e.message ?: "Invalid URL"
            return
        }
        val token = ClashProfileEntity.urlToken(trimmed)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val service = ServiceProvider.service ?: error("Service is not connected")
                service.profileService.updateProfileToken(profile.id, token)
                loadProfiles()
                // Fetch the new URL immediately so editing the link also updates its content.
                refreshProfile(context, profile.copy(token = token))
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { errorMessage = e.message ?: "Unable to update profile URL" }
            }
        }
    }

    fun saveProfileConfig(
        context: Context,
        profile: ClashProfileEntity,
        content: String,
        onResult: (Boolean, String) -> Unit,
    ) {
        if (!isValidClashConfig(content)) {
            onResult(false, "Invalid config: not a valid Clash YAML config")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            var candidate: File? = null
            try {
                val service = ServiceProvider.service ?: error("Service is not connected")
                val target = File(profile.file)
                val data = content.toByteArray(Charsets.UTF_8)
                candidate = writeValidationCandidate(service, target, data)
                writeAtomically(target, data)
                val info = ClashProfileEntity.parseSubscriptionInfo(content)
                service.profileService.updateProfileSubscriptionInfo(
                    profile.id,
                    info.expireTime,
                    info.usedTraffic,
                    info.totalTraffic,
                    System.currentTimeMillis()
                )
                loadProfiles()
                withContext(Dispatchers.Main) { onResult(true, "Config saved") }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onResult(false, e.message ?: "Failed to save config") }
            } finally {
                candidate?.delete()
            }
        }
    }

    fun readProfileConfig(profile: ClashProfileEntity): Result<String> {
        return runCatching {
            val file = File(profile.file)
            if (!file.isFile) error("Config file does not exist")
            file.readText()
        }
    }

    private fun writeAtomically(target: File, data: ByteArray) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(temp).use { output ->
            output.write(data)
            output.fd.sync()
        }
        if (target.exists() && !target.delete()) {
            temp.delete()
            error("Unable to replace ${target.name}")
        }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    private fun writeValidationCandidate(
        service: IClashService,
        target: File,
        data: ByteArray,
    ): File {
        val candidate = File(target.parentFile, "${target.name}.validation-${System.nanoTime()}")
        writeAtomically(candidate, data)
        val error = service.validateProfile(candidate.absolutePath)
        if (error.isNotBlank()) {
            candidate.delete()
            throw IllegalArgumentException(error)
        }
        return candidate
    }

    private fun parseSubscriptionHeader(header: String?): ClashProfileEntity.SubscriptionInfo {
        var expireTime = 0L
        var usedTraffic = 0L
        var totalTraffic = 0L

        if (!header.isNullOrBlank()) {
            try {
                for (pair in header.split(";")) {
                    val trimmed = pair.trim()
                    when {
                        trimmed.startsWith("expire=") -> expireTime = trimmed.substringAfter("=").toLongOrNull() ?: 0
                        trimmed.startsWith("download=") -> usedTraffic += trimmed.substringAfter("=").toLongOrNull() ?: 0
                        trimmed.startsWith("upload=") -> usedTraffic += trimmed.substringAfter("=").toLongOrNull() ?: 0
                        trimmed.startsWith("total=") -> totalTraffic = trimmed.substringAfter("=").toLongOrNull() ?: 0
                        trimmed.startsWith("traffic=") -> totalTraffic = trimmed.substringAfter("=").toLongOrNull() ?: 0
                    }
                }
            } catch (e: Exception) {
                Log.w("ProfilesViewModel", "Failed to parse subscription header", e)
            }
        }
        return ClashProfileEntity.SubscriptionInfo(expireTime, usedTraffic, totalTraffic)
    }

    fun importFromUrl(context: Context, name: String, url: String) {
        val trimmedName = name.trim()
        val trimmedUrl = url.trim()
        if (trimmedName.isEmpty() || trimmedUrl.isEmpty()) {
            importStatus = ImportStatus.Error
            importMessage = "Name and URL cannot be empty"
            return
        }
        importStatus = ImportStatus.Importing
        viewModelScope.launch(Dispatchers.IO) {
            var cache: File? = null
            try {
                val downloaded = downloadProfile(trimmedUrl)
                val profilesDir = context.filesDir.resolve(Constants.PROFILES_DIR).apply { mkdirs() }
                cache = FileUtils.generateRandomFile(profilesDir, ".yaml")
                writeAtomically(cache, downloaded.data)

                val service = ServiceProvider.service ?: error("Service is not connected")
                val validationError = service.validateProfile(cache.absolutePath)
                if (validationError.isNotBlank()) throw IllegalArgumentException(validationError)
                service.profileService.addProfile(
                    ClashProfileEntity(
                        name = trimmedName,
                        token = ClashProfileEntity.urlToken(trimmedUrl),
                        file = cache.absolutePath,
                        active = true,
                        lastUpdate = System.currentTimeMillis(),
                        expireTime = downloaded.info.expireTime,
                        usedTraffic = downloaded.info.usedTraffic,
                        totalTraffic = downloaded.info.totalTraffic
                    )
                )
                ServiceProvider.cachedProxyPacket = null

                withContext(Dispatchers.Main) {
                    importStatus = ImportStatus.Success
                    loadProfiles()
                }
            } catch (e: Exception) {
                cache?.delete()
                withContext(Dispatchers.Main) {
                    importStatus = ImportStatus.Error
                    importMessage = e.message ?: "Unknown error"
                }
            }
        }
    }

    fun importFromFile(context: Context, name: String, uri: Uri) {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            importStatus = ImportStatus.Error
            importMessage = "Name cannot be empty"
            return
        }
        importStatus = ImportStatus.Importing
        viewModelScope.launch(Dispatchers.IO) {
            var cache: File? = null
            try {
                val data = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw NullPointerException("Unable to open config file")
                val content = String(data, Charsets.UTF_8)
                if (!isValidClashConfig(content)) {
                    throw Exception("Invalid config: not a valid Clash YAML config")
                }

                val profilesDir = context.filesDir.resolve(Constants.PROFILES_DIR).apply { mkdirs() }
                cache = FileUtils.generateRandomFile(profilesDir, ".yaml")
                writeAtomically(cache, data)
                val subscriptionInfo = ClashProfileEntity.parseSubscriptionInfo(content)

                val service = ServiceProvider.service ?: error("Service is not connected")
                val validationError = service.validateProfile(cache.absolutePath)
                if (validationError.isNotBlank()) throw IllegalArgumentException(validationError)
                service.profileService.addProfile(
                    ClashProfileEntity(
                        name = trimmedName,
                        token = ClashProfileEntity.fileToken(uri.toString()),
                        file = cache.absolutePath,
                        active = true,
                        lastUpdate = System.currentTimeMillis(),
                        expireTime = subscriptionInfo.expireTime,
                        usedTraffic = subscriptionInfo.usedTraffic,
                        totalTraffic = subscriptionInfo.totalTraffic
                    )
                )
                ServiceProvider.cachedProxyPacket = null

                withContext(Dispatchers.Main) {
                    importStatus = ImportStatus.Success
                    loadProfiles()
                }
            } catch (e: Exception) {
                cache?.delete()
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

    fun clearNotice() {
        noticeMessage = null
    }

    fun clearError() {
        errorMessage = null
    }

    override fun onCleared() {
        super.onCleared()
        isObserving = false
        connectionListener?.let { ServiceProvider.removeConnectionListener(it) }
        connectionListener = null
    }

    companion object {
        const val DEFAULT_TIMEOUT = 30 * 1000

        fun isValidClashConfig(content: String): Boolean {
            val trimmed = content.trim()
            if (trimmed.isEmpty()) return false
            if (trimmed.startsWith("<") || trimmed.startsWith("{") || trimmed.startsWith("[")) return false
            if (!trimmed.contains(":")) return false
            val topLevelKeys = setOf(
                "proxies", "proxy-groups", "proxy-providers", "rules", "sub-rules",
                "rule-providers", "port", "socks-port", "mixed-port", "dns", "tun", "hosts"
            )
            return trimmed.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .any { line -> line.substringBefore(':').trim() in topLevelKeys }
        }
    }
}

private data class DownloadedProfile(
    val data: ByteArray,
    val info: ClashProfileEntity.SubscriptionInfo
)

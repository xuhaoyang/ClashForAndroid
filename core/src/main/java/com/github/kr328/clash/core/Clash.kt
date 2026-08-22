package com.github.kr328.clash.core

import android.content.Context
import com.github.kr328.clash.core.event.BandwidthEvent
import com.github.kr328.clash.core.event.LogEvent
import com.github.kr328.clash.core.event.ProcessEvent
import com.github.kr328.clash.core.event.SpeedEvent
import com.github.kr328.clash.core.model.*
import com.github.kr328.clash.core.utils.Log
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class Clash(
    context: Context,
    clashDir: File,
    controllerPath: File,
    listener: (ProcessEvent) -> Unit,
    private val logListener: ((LogEvent) -> Unit)? = null
) {
    companion object {
        const val DEFAULT_URL_TEST_TIMEOUT = 5000
        const val DEFAULT_URL_TEST_URL = "https://cp.cloudflare.com/generate_204"

        @Volatile
        var protectCallback: ((Int) -> Boolean)? = null

        @Volatile
        var instance: Clash? = null

        private val defaultJson = Json { encodeDefaults = true }
        private val lenientJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }

    private val context = context.applicationContext
    private val clashDir = clashDir.absolutePath
    private val listener = listener

    private var requestId = 0L
    private val requestCallbacks = ConcurrentHashMap<String, (String) -> Unit>()

    val process = ClashProcess(this, listener)

    init {
        instance = this
        try {
            GoBridge.call {
                Core.callSetEventListener { }
            }
            GoBridge.registerCallback("_event") { result ->
                if (result != null) {
                    handleEvent(result)
                }
            }
        } catch (e: Exception) {
            Log.e("Failed to set event listener", e)
        }
    }

    private fun generateRequestId(): String {
        return (++requestId).toString()
    }

    private fun sendAction(method: String, data: String? = null, callback: ((String) -> Unit)? = null) {
        val id = generateRequestId()
        val action = mutableMapOf<String, String>(
            "id" to id.toString(),
            "method" to method
        )
        if (data != null) {
            action["data"] = data
        }

        if (callback != null) {
            GoBridge.registerCallback(id) { result ->
                if (result != null) {
                    callback(result)
                }
                GoBridge.unregisterCallback(id)
            }
        }

        GoBridge.callAsync {
            Core.invokeAction(defaultJson.encodeToString(action))
        }
    }

    private fun sendActionSync(method: String, data: String? = null, timeout: Long = 15000): String? {
        val lock = Object()
        var result: String? = null

        sendAction(method, data) {
            result = it
            synchronized(lock) {
                lock.notify()
            }
        }

        synchronized(lock) {
            lock.wait(timeout)
        }

        return result
    }

    private fun handleEvent(result: String) {
        try {
            val json = lenientJson.parseToJsonElement(result) as JsonObject
            val type = json["type"]?.jsonPrimitive?.content

            when (type) {
                "log" -> {
                    val data = json["data"] as? JsonObject
                    val logLevel = data?.get("LogLevel")?.jsonPrimitive?.content
                    val payload = data?.get("Payload")?.jsonPrimitive?.content
                    
                    val eventLevel = when (logLevel?.uppercase()) {
                        "WARNING", "WARN" -> LogEvent.Level.WARN
                        "ERROR", "ERR" -> LogEvent.Level.ERROR
                        "DEBUG" -> LogEvent.Level.DEBUG
                        else -> LogEvent.Level.INFO
                    }
                    
                    logListener?.invoke(LogEvent(eventLevel, payload ?: ""))
                    
                    when (logLevel) {
                        "info", "INFO" -> Log.i("[GO] $payload")
                        "warning", "WARNING", "warn", "WARN" -> Log.w("[GO] $payload")
                        "error", "ERROR", "err", "ERR" -> Log.e("[GO] $payload")
                        "debug", "DEBUG" -> Log.debug("[GO] $payload")
                        else -> Log.i("[GO] $payload")
                    }
                }
                "request" -> {
                    val data = json["data"] as? JsonObject
                    val requestPayload = data?.toString() ?: ""
                    logListener?.invoke(LogEvent(LogEvent.Level.INFO, "[REQUEST] $requestPayload"))
                }
                "delay" -> {
                    val data = json["data"] as? JsonObject
                    val delayPayload = data?.toString() ?: ""
                    logListener?.invoke(LogEvent(LogEvent.Level.INFO, "[DELAY] $delayPayload"))
                }
                "loaded" -> {
                    logListener?.invoke(LogEvent(LogEvent.Level.INFO, "Profile loaded"))
                }
            }
        } catch (e: Exception) {
            Log.w("Handle event failure", e)
        }
    }

    fun loadProfile(file: File, selected: Map<String, String>): List<String> {
        return try {
            val configContent = file.readText()
            Log.i("LoadProfile: Original file: ${file.absolutePath}, size: ${configContent.length}")
            Log.i("LoadProfile: First 500 chars: ${configContent.take(500)}")

            val configFile = File(clashDir, "config.yaml")
            configFile.parentFile?.mkdirs()
            configFile.writeText(configContent)
            Log.i("LoadProfile: Config written to: ${configFile.absolutePath}")

            val mmdbFile = File(clashDir, "geoip.metadb")
            if (!mmdbFile.exists()) {
                Log.i("LoadProfile: MMDB file not found, attempting to download...")
                downloadMMDB(mmdbFile)
            }

            val geositeFile = File(clashDir, "GeoSite.dat")
            if (!geositeFile.exists()) {
                Log.i("LoadProfile: GeoSite.dat file not found, attempting to download...")
                downloadGeoSite(geositeFile)
            }

            quickSetupCore(selected)

            emptyList()
        } catch (e: Exception) {
            Log.e("Load profile failed", e)
            throw IOException("Load profile failed: ${e.message}", e)
        }
    }

    /**
     * Initialize core with default config (no profile file).
     * Used when no active profile is set but core needs to run.
     */
    fun initCoreDefault() {
        Log.i("initCoreDefault: initializing core with default config")
        val mmdbFile = File(clashDir, "geoip.metadb")
        if (!mmdbFile.exists()) {
            Log.i("initCoreDefault: MMDB file not found, attempting to download...")
            downloadMMDB(mmdbFile)
        }
        val geositeFile = File(clashDir, "GeoSite.dat")
        if (!geositeFile.exists()) {
            Log.i("initCoreDefault: GeoSite.dat file not found, attempting to download...")
            downloadGeoSite(geositeFile)
        }
        quickSetupCore(emptyMap())
    }

    private fun quickSetupCore(selected: Map<String, String>) {
        val initParams = InitParams(
            homeDir = clashDir,
            version = 31
        )

        val setupParams = SetupParams(
            testUrl = DEFAULT_URL_TEST_URL,
            selectedMap = selected
        )

        Log.i("quickSetupCore: enter, clashDir=$clashDir, exists=${File(clashDir).exists()}")
        Log.i("quickSetupCore: config.yaml exists=${File(clashDir, "config.yaml").exists()}")
        Log.i("quickSetupCore: selected map size=${selected.size}")
        for ((k, v) in selected) {
            Log.i("quickSetupCore: selected[$k]=$v")
        }

        var error: String? = null
        val lock = Object()

        GoBridge.registerCallback("_quickSetup") { result ->
            Log.i("quickSetupCore: callback received, result=$result")
            if (result != null) {
                error = result
                synchronized(lock) {
                    lock.notify()
                }
            }
            GoBridge.unregisterCallback("_quickSetup")
        }

        val initParamsJson = defaultJson.encodeToString(initParams)
        val setupParamsJson = defaultJson.encodeToString(setupParams)
        Log.i("quickSetupCore: calling Core.quickSetup, initParams=$initParamsJson, setupParams=$setupParamsJson")

        GoBridge.callAsync {
            try {
                Core.quickSetup(initParamsJson, setupParamsJson)
                Log.i("quickSetupCore: Core.quickSetup returned")
            } catch (e: Exception) {
                Log.e("quickSetupCore: Core.quickSetup threw exception", e)
                error = e.message
                synchronized(lock) {
                    lock.notify()
                }
            }
        }

        synchronized(lock) {
            lock.wait(15000)
        }

        if (error != null && error!!.isNotEmpty()) {
            Log.e("quickSetupCore: setup failed with error: $error")
            throw IOException("Setup failed: $error")
        }

        Log.i("quickSetupCore: core setup completed successfully")
        // Start receiving Go core logs
        sendAction("startLog")
        Log.i("quickSetupCore: startLog sent to receive Go core logs")
    }

    private fun downloadMMDB(mmdbFile: File) {
        val keccakUrl = "https://hub.keccak.top/MetaCubeX/meta-rules-dat/releases/download/latest/geoip.metadb"
        val originalUrl = "https://github.com/MetaCubeX/meta-rules-dat/releases/download/latest/geoip.metadb"
        val proxyUrl = "https://gh-proxy.com/$originalUrl"

        fun tryDownload(urlStr: String, label: String): Boolean {
            return try {
                Log.i("Downloading MMDB from $label: $urlStr")
                val url = java.net.URL(urlStr)
                val connection = url.openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 30000
                connection.readTimeout = 60000
                connection.requestMethod = "GET"

                val inputStream = connection.inputStream
                val outputStream = mmdbFile.outputStream()
                inputStream.copyTo(outputStream)
                inputStream.close()
                outputStream.close()
                connection.disconnect()

                Log.i("MMDB downloaded successfully from $label: ${mmdbFile.length()} bytes")
                true
            } catch (e: Exception) {
                Log.w("Failed to download MMDB from $label: ${e.message}")
                false
            }
        }

        if (!tryDownload(keccakUrl, "Keccak")) {
            if (!tryDownload(proxyUrl, "GitHub Proxy")) {
                if (!tryDownload(originalUrl, "GitHub")) {
                    Log.w("All MMDB download attempts failed, using empty placeholder")
                    mmdbFile.writeBytes(ByteArray(0))
                }
            }
        }
    }

    private fun downloadGeoSite(geositeFile: File) {
        val keccakUrl = "https://hub.keccak.top/MetaCubeX/meta-rules-dat/releases/download/latest/geosite.dat"
        val originalUrl = "https://github.com/MetaCubeX/meta-rules-dat/releases/download/latest/geosite.dat"
        val proxyUrl = "https://gh-proxy.com/$originalUrl"

        fun tryDownload(urlStr: String, label: String): Boolean {
            return try {
                Log.i("Downloading GeoSite.dat from $label: $urlStr")
                val url = java.net.URL(urlStr)
                val connection = url.openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 30000
                connection.readTimeout = 60000
                connection.requestMethod = "GET"

                val inputStream = connection.inputStream
                val outputStream = geositeFile.outputStream()
                inputStream.copyTo(outputStream)
                inputStream.close()
                outputStream.close()
                connection.disconnect()

                Log.i("GeoSite.dat downloaded successfully from $label: ${geositeFile.length()} bytes")
                true
            } catch (e: Exception) {
                Log.w("Failed to download GeoSite.dat from $label: ${e.message}")
                false
            }
        }

        if (!tryDownload(keccakUrl, "Keccak")) {
            if (!tryDownload(proxyUrl, "GitHub Proxy")) {
                if (!tryDownload(originalUrl, "GitHub")) {
                    Log.w("All GeoSite.dat download attempts failed, using empty placeholder")
                    geositeFile.writeBytes(ByteArray(0))
                }
            }
        }
    }

    fun queryGeneral(): GeneralPacket {
        return try {
            val result = sendActionSync("getConfig")
            if (result != null) {
                val json = lenientJson.parseToJsonElement(result) as JsonObject
                val data = json["data"]
                val code = json["code"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1

                if (data != null && code == 0) {
                    val config = lenientJson.decodeFromJsonElement(Config.serializer(), data)
                    GeneralPacket(
                        GeneralPacket.Ports(
                            config.mixedPort ?: 0,
                            0, 0, 0
                        ),
                        GeneralPacket.Mode.valueOf(config.mode?.uppercase() ?: "DIRECT")
                    )
                } else {
                    GeneralPacket(
                        GeneralPacket.Ports(0, 0, 0, 0),
                        GeneralPacket.Mode.DIRECT
                    )
                }
            } else {
                GeneralPacket(
                    GeneralPacket.Ports(0, 0, 0, 0),
                    GeneralPacket.Mode.DIRECT
                )
            }
        } catch (e: Exception) {
            Log.w("Query general failed", e)
            GeneralPacket(
                GeneralPacket.Ports(0, 0, 0, 0),
                GeneralPacket.Mode.DIRECT
            )
        }
    }

    fun queryProxies(): RawProxyPacket {
        return try {
            val result = sendActionSync("getProxies")
            if (result != null) {
                Log.i("Query proxies raw result length: ${result.length}")
                Log.i("Query proxies raw result: ${result.take(500)}")
                val json = lenientJson.parseToJsonElement(result) as JsonObject
                val data = json["data"]
                val code = json["code"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1

                Log.i("Query proxies code: $code, data exists: ${data != null}")
                if (data != null) {
                    Log.i("Query proxies data length: ${data.toString().length}")
                    Log.i("Query proxies data preview: ${data.toString().take(300)}")
                }

                if (data != null && code == 0) {
                    val proxiesData = lenientJson.decodeFromJsonElement(ProxiesData.serializer(), data)
                    Log.i("Query proxies decoded: mode=${proxiesData.mode}, all count=${proxiesData.all.size}, proxies count=${proxiesData.proxies.size}")
                    
                    if (proxiesData.proxies.isNotEmpty()) {
                        val firstKey = proxiesData.proxies.keys.first()
                        val firstProxy = proxiesData.proxies[firstKey]
                        Log.i("First proxy: name=${firstProxy?.name}, type=${firstProxy?.type}, all=${firstProxy?.all}, now=${firstProxy?.now}")
                    }
                    
                    RawProxyPacket(proxiesData.mode, proxiesData.proxies.mapValues { entry ->
                        RawProxyPacket.RawProxy(
                            name = entry.key,
                            type = entry.value.type ?: "",
                            all = entry.value.all ?: emptyList(),
                            now = entry.value.now,
                            history = entry.value.history?.map { h -> RawProxyPacket.RawProxy.History(h.delay) } ?: emptyList()
                        )
                    })
                } else {
                    Log.w("Query proxies failed: code=$code, data=$data")
                    RawProxyPacket("DIRECT", emptyMap())
                }
            } else {
                Log.w("Query proxies result is null")
                RawProxyPacket("DIRECT", emptyMap())
            }
        } catch (e: Exception) {
            Log.w("Query proxies failed", e)
            RawProxyPacket("DIRECT", emptyMap())
        }
    }

    fun setSelectProxy(key: String, value: String) {
        val params = mapOf(
            "group-name" to key,
            "proxy-name" to value
        )
        sendAction("changeProxy", defaultJson.encodeToString(params))
    }

    fun setMode(mode: String) {
        val modeValue = mode.lowercase()
        Log.i("setMode: setting mode to $modeValue")
        sendAction("updateConfig", buildJsonObject {
            put("mode", modeValue)
        }.toString())
    }

    fun setIPv6Enabled(enabled: Boolean) {
        Log.i("setIPv6Enabled: setting ipv6 to $enabled")
        sendAction("updateConfig", buildJsonObject {
            put("ipv6", enabled)
        }.toString())
    }

    fun setHosts(hosts: Map<String, String>) {
        Log.i("setHosts: setting ${hosts.size} hosts")
        val hostsJson = buildJsonObject {
            hosts.forEach { (key, value) ->
                put(key, value)
            }
        }
        sendAction("updateConfig", buildJsonObject {
            put("hosts", hostsJson)
        }.toString())
    }

    fun startUrlTest(proxies: List<String>, callback: (String, Long) -> Unit) {
        Log.i("startUrlTest: testing ${proxies.size} proxies")
        proxies.forEachIndexed { index, proxy ->
            Log.i("startUrlTest: proxy $index: $proxy")
            val params = buildJsonObject {
                put("proxy-name", proxy)
                put("test-url", DEFAULT_URL_TEST_URL)
                put("timeout", DEFAULT_URL_TEST_TIMEOUT)
            }
            val paramsJson = params.toString()
            Log.i("startUrlTest: params for $proxy: $paramsJson")
            sendAction("asyncTestDelay", paramsJson) { result ->
                Log.i("startUrlTest: got result for $proxy, raw: $result")
                var name = proxy
                var value = -1L
                try {
                    val json = lenientJson.parseToJsonElement(result) as JsonObject
                    val code = json["code"]?.jsonPrimitive?.content?.toIntOrNull()
                    val dataElement = json["data"]

                    Log.i("startUrlTest: result for $proxy: code=$code, dataElement=$dataElement")

                    val delayJson = when {
                        dataElement is JsonObject -> {
                            Log.i("startUrlTest: data is JsonObject")
                            dataElement
                        }
                        dataElement is JsonPrimitive && dataElement.isString -> {
                            val dataStr = dataElement.content
                            if (dataStr.isEmpty()) {
                                Log.w("startUrlTest: data is empty string for $proxy, core returned no data (likely unmarshal or test failed)")
                                null
                            } else {
                                Log.i("startUrlTest: data is string, parsing as JSON: $dataStr")
                                try {
                                    lenientJson.parseToJsonElement(dataStr) as JsonObject
                                } catch (e: Exception) {
                                    Log.w("startUrlTest: failed to parse data string as JSON: $dataStr", e)
                                    null
                                }
                            }
                        }
                        else -> {
                            Log.w("startUrlTest: unexpected data type: ${dataElement?.javaClass?.simpleName}")
                            null
                        }
                    }

                    if (delayJson != null) {
                        name = delayJson["name"]?.jsonPrimitive?.content ?: proxy
                        val valueInt = delayJson["value"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1
                        value = valueInt.toLong()
                        Log.i("startUrlTest: parsed for $proxy: name=$name, value=$value")
                    } else {
                        Log.w("startUrlTest: no valid delay data for $proxy")
                    }
                } catch (e: Exception) {
                    Log.w("Url test callback failed", e)
                }
                callback(name, value)
            }
        }
    }

    fun startTunDevice(fdInt: Int, mtu: Int) {
        val stack = "gvisor"
        val address = "172.19.0.1/30"
        val dns = "172.19.0.2"

        Log.i("Clash.startTunDevice: enter, mtu=$mtu, address=$address, dns=$dns")
        Log.i("Clash.startTunDevice: protectCallback set=${protectCallback != null}")
        Log.i("Clash.startTunDevice: fdInt=$fdInt, calling Core.startTun")

        GoBridge.callAsync {
            try {
                Core.startTun(
                    fdInt,
                    { fd -> protectCallback?.invoke(fd) ?: false },
                    { _, _, _, _ -> "" },
                    stack,
                    address,
                    dns
                )
                Log.i("Clash.startTunDevice: Core.startTun returned successfully")
            } catch (e: Exception) {
                Log.e("Clash.startTunDevice: Core.startTun failed", e)
            }
        }
    }

    fun stopTunDevice() {
        GoBridge.callAsync {
            Core.stopTun()
        }
    }

    fun pullSpeedEvent(callback: (SpeedEvent) -> Unit) {
        val thread = Thread {
            while (!Thread.currentThread().isInterrupted) {
                try {
                    val result = GoBridge.call { Core.getTraffic(true) }
                    if (result != null && result.isNotEmpty()) {
                        val traffic = lenientJson.decodeFromString(Traffic.serializer(), result)
                        callback(SpeedEvent(traffic.up, traffic.down))
                    }
                    Thread.sleep(1000)
                } catch (e: Exception) {
                    Log.w("Pull speed failed", e)
                    Thread.sleep(1000)
                }
            }
        }
        thread.start()
    }

    fun pullLogsEvent(callback: (LogEvent) -> Unit) {
        sendAction("startLog")
    }

    fun pullBandwidthEvent(callback: (BandwidthEvent) -> Unit) {
        val thread = Thread {
            Log.i("pullBandwidthEvent: thread started")
            while (!Thread.currentThread().isInterrupted) {
                try {
                    val result = GoBridge.call { Core.getTotalTraffic(true) }
                    Log.i("pullBandwidthEvent: raw result=$result")
                    if (result != null && result.isNotEmpty()) {
                        val traffic = lenientJson.decodeFromString(Traffic.serializer(), result)
                        Log.i("pullBandwidthEvent: parsed up=${traffic.up}, down=${traffic.down}")
                        callback(BandwidthEvent(traffic.up, traffic.down))
                    } else {
                        Log.i("pullBandwidthEvent: result is null or empty")
                    }
                    Thread.sleep(1000)
                } catch (e: Exception) {
                    Log.w("Pull bandwidth failed", e)
                    Thread.sleep(1000)
                }
            }
            Log.i("pullBandwidthEvent: thread stopped")
        }
        thread.start()
    }
}

@kotlinx.serialization.Serializable
data class Config(
    val mode: String? = null,
    @kotlinx.serialization.SerialName("mixed-port")
    val mixedPort: Int? = null,
    @kotlinx.serialization.SerialName("allow-lan")
    val allowLan: Boolean? = null,
    val ipv6: Boolean? = null
)

@kotlinx.serialization.Serializable
data class ProxiesData(
    val mode: String = "RULE",
    val all: List<String> = emptyList(),
    val proxies: Map<String, ProxyInfo> = emptyMap()
)

@kotlinx.serialization.Serializable
data class ProxyInfo(
    val name: String? = null,
    val type: String? = null,
    val all: List<String>? = null,
    val now: String = "",
    val history: List<History>? = null
) {
    @kotlinx.serialization.Serializable
    data class History(
        val delay: Long
    )
}

@kotlinx.serialization.Serializable
data class Delay(
    val url: String? = null,
    val name: String? = null,
    val value: Int = -1
)

@kotlinx.serialization.Serializable
data class Traffic(
    val up: Long = 0,
    val down: Long = 0
)

@kotlinx.serialization.Serializable
data class InitParams(
    @kotlinx.serialization.SerialName("home-dir")
    val homeDir: String,
    val version: Int
)

@kotlinx.serialization.Serializable
data class SetupParams(
    @kotlinx.serialization.SerialName("test-url")
    val testUrl: String,
    @kotlinx.serialization.SerialName("selected-map")
    val selectedMap: Map<String, String>
)
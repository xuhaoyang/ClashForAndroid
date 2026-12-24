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
import java.util.concurrent.atomic.AtomicLong

class Clash(
    context: Context,
    clashDir: File,
    controllerPath: File,
    listener: (ProcessEvent) -> Unit,
    private val logListener: ((LogEvent) -> Unit)? = null
) {
    companion object {
        const val DEFAULT_URL_TEST_TIMEOUT = 5000
        // Standard mihomo probe: valid 204 endpoint, HTTPS avoids provider
        // interception. Manual tests below enable unified-delay to exclude
        // TCP/TLS setup from the reported number.
        const val DEFAULT_URL_TEST_URL = "https://www.gstatic.com/generate_204"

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

    private val requestId = AtomicLong(0L)
    private val requestCallbacks = ConcurrentHashMap<String, (String) -> Unit>()
    @Volatile
    private var speedThread: Thread? = null
    @Volatile
    private var bandwidthThread: Thread? = null
    @Volatile
    private var coreDirectoryInitialized = false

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
        return requestId.incrementAndGet().toString()
    }

    private fun sendAction(method: String, data: String? = null, callback: ((String) -> Unit)? = null): String {
        val id = generateRequestId()
        val action = mutableMapOf<String, String>(
            "id" to id,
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
        return id
    }

    private fun sendActionSync(method: String, data: String? = null, timeout: Long = 15000): String? {
        val lock = Object()
        var result: String? = null

        val id = sendAction(method, data) {
            result = it
            synchronized(lock) {
                lock.notifyAll()
            }
        }

        val deadline = System.currentTimeMillis() + timeout
        synchronized(lock) {
            while (result == null) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) break
                lock.wait(remaining)
            }
        }

        if (result == null) {
            // Avoid leaking a callback when the core never answers.
            GoBridge.unregisterCallback(id)
        }
        return result
    }

    /**
     * Returns true when the native thread and Go runtime are still responsive.
     * Uses a side-effect-free call so the watchdog never steals queued results
     * from the event pump.
     */
    fun isCoreResponsive(timeoutMs: Long = 3000L): Boolean {
        return try {
            GoBridge.call(timeoutMs) { Core.getTraffic(true) }
            GoBridge.lastPollSuccessAgeNanos < 15_000_000_000L
        } catch (e: Exception) {
            Log.w("Core responsiveness check failed", e)
            false
        }
    }

    private fun sendActionChecked(method: String, data: String? = null, timeout: Long = 15000): String {
        val result = sendActionSync(method, data, timeout)
            ?: throw IOException("Timed out waiting for $method")
        val json = lenientJson.parseToJsonElement(result) as? JsonObject
            ?: throw IOException("Invalid response for $method")
        val code = json["code"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1
        val dataElement = json["data"]
        val message = when {
            dataElement == null -> ""
            dataElement is JsonPrimitive && dataElement.isString -> dataElement.content
            else -> dataElement.toString()
        }
        if (code != 0 || message.isNotBlank()) {
            throw IOException(message.ifBlank { "$method failed" })
        }
        return message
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

    fun loadProfile(
        file: File,
        selected: Map<String, String>,
        hosts: Map<String, String> = emptyMap()
    ): List<String> {
        return try {
            if (!file.isFile || file.length() == 0L) {
                throw IOException("Profile file is missing or empty")
            }
            val configContent = file.readText()
            Log.i("LoadProfile: Original file: ${file.absolutePath}, size: ${configContent.length}")
            Log.i("LoadProfile: First 500 chars: ${configContent.take(500)}")

            val configFile = File(clashDir, "config.yaml")
            configFile.parentFile?.mkdirs()
            configFile.writeText(configContent)
            Log.i("LoadProfile: Config written to: ${configFile.absolutePath}")

            // mihomo downloads geodata on demand when a rule actually needs it.
            // Doing an unconditional pre-download here blocked startup for every
            // profile (and for the empty default config) when GitHub was slow.
            removeEmptyGeoFiles()

            quickSetupCore(selected, hosts)

            emptyList()
        } catch (e: Exception) {
            Log.e("Load profile failed", e)
            throw IOException("Load profile failed: ${e.message}", e)
        }
    }

    /**
     * Fully parses [file] with mihomo without touching the running config.
     * Returns an empty string when valid, otherwise the native parser error.
     */
    fun validateConfig(file: File): String {
        if (!file.isFile || file.length() == 0L) return "Config file is missing or empty"
        if (!coreDirectoryInitialized) {
            val initResult = sendActionSync(
                "initClash",
                defaultJson.encodeToString(InitParams(homeDir = clashDir, version = 31)),
                timeout = 10000
            ) ?: throw IOException("Timed out while initializing config validation")
            val initJson = lenientJson.parseToJsonElement(initResult) as? JsonObject
                ?: throw IOException("Invalid validation initialization response")
            val initCode = initJson["code"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1
            if (initCode != 0) throw IOException("Unable to initialize config validation")
            coreDirectoryInitialized = true
        }

        val result = sendActionSync("validateConfig", file.absolutePath, timeout = 60000)
            ?: throw IOException("Timed out while validating the configuration")
        val json = lenientJson.parseToJsonElement(result) as? JsonObject
            ?: throw IOException("Invalid validation response")
        val code = json["code"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1
        val data = json["data"]
        val message = when {
            data == null -> ""
            data is JsonPrimitive && data.isString -> data.content
            else -> data.toString()
        }
        if (code != 0) return message.ifBlank { "Config validation failed" }
        return message
    }

    /**
     * Initialize core with default config (no profile file).
     * Used when no active profile is set but core needs to run.
     */
    fun initCoreDefault(hosts: Map<String, String> = emptyMap()) {
        Log.i("initCoreDefault: initializing core with default config")
        removeEmptyGeoFiles()
        val dir = File(clashDir).apply { mkdirs() }
        File(dir, "config.yaml").writeText(
            """
            mixed-port: 0
            allow-lan: false
            mode: rule
            log-level: info
            ipv6: false
            """.trimIndent()
        )
        quickSetupCore(emptyMap(), hosts)
    }

    private fun removeEmptyGeoFiles() {
        listOf("geoip.metadb", "GeoSite.dat", "Country.mmdb", "GeoIP.dat").forEach { name ->
            val file = File(clashDir, name)
            if (file.exists() && file.length() == 0L) file.delete()
        }
    }

    private fun quickSetupCore(selected: Map<String, String>, hosts: Map<String, String> = emptyMap()) {
        val initParams = InitParams(
            homeDir = clashDir,
            version = 31
        )

        val setupParams = SetupParams(
            testUrl = DEFAULT_URL_TEST_URL,
            selectedMap = selected,
            hosts = hosts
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

        val deadline = System.currentTimeMillis() + 15000
        synchronized(lock) {
            while (error == null) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) break
                lock.wait(remaining)
            }
        }

        if (error == null) {
            GoBridge.unregisterCallback("_quickSetup")
            throw IOException("Timed out while loading the Clash configuration")
        }
        if (error != null && error!!.isNotEmpty()) {
            Log.e("quickSetupCore: setup failed with error: $error")
            throw IOException("Setup failed: $error")
        }

        Log.i("quickSetupCore: core setup completed successfully")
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
                            config.port ?: 0,
                            config.socksPort ?: 0,
                            0,
                            config.mixedPort ?: 0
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

    /** Returns the proxy group and selection used by the current mode as JSON. */
    fun queryModeProxies(): String {
        val result = sendActionSync("getModeProxies") ?: return "{}"
        val json = lenientJson.parseToJsonElement(result) as? JsonObject ?: return "{}"
        if (json["code"]?.jsonPrimitive?.content?.toIntOrNull() != 0) return "{}"
        return json["data"]?.toString() ?: "{}"
    }

    fun setSelectProxy(key: String, value: String) {
        val params = mapOf(
            "group-name" to key,
            "proxy-name" to value
        )
        sendActionChecked("changeProxy", defaultJson.encodeToString(params), timeout = 10000)
    }

    fun setMode(mode: String) {
        val modeValue = mode.lowercase()
        Log.i("setMode: setting mode to $modeValue")
        sendActionChecked("updateConfig", buildJsonObject {
            put("mode", modeValue)
        }.toString())
    }

    fun setIPv6Enabled(enabled: Boolean) {
        Log.i("setIPv6Enabled: setting ipv6 to $enabled")
        sendActionChecked("updateConfig", buildJsonObject {
            put("ipv6", enabled)
        }.toString())
    }

    fun shutdown() {
        Log.i("shutdown: stopping listeners and releasing core resources")
        sendActionSync("shutdown", timeout = 5000)
    }

    fun startUrlTest(proxies: List<String>, callback: (String, Long) -> Unit) {
        Log.i("startUrlTest: testing ${proxies.size} proxies")
        proxies.forEachIndexed { index, proxy ->
            Log.i("startUrlTest: proxy $index: $proxy")
            val params = buildJsonObject {
                put("proxy-name", proxy)
                put("test-url", DEFAULT_URL_TEST_URL)
                put("timeout", DEFAULT_URL_TEST_TIMEOUT)
                put("unified-delay", true)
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
        if (speedThread?.isAlive == true) return
        val thread = Thread {
            while (!Thread.currentThread().isInterrupted) {
                try {
                    val result = GoBridge.call { Core.getTraffic(true) }
                    if (result != null && result.isNotEmpty()) {
                        val traffic = lenientJson.decodeFromString(Traffic.serializer(), result)
                        callback(SpeedEvent(traffic.up, traffic.down))
                    }
                    Thread.sleep(1000)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                } catch (e: Exception) {
                    Log.w("Pull speed failed", e)
                    runCatching { Thread.sleep(1000) }
                }
            }
        }
        speedThread = thread
        thread.start()
    }

    fun stopSpeedPulling() {
        speedThread?.interrupt()
        speedThread = null
    }

    fun pullLogsEvent(callback: (LogEvent) -> Unit) {
        sendAction("startLog")
    }

    fun stopLogsEvent() {
        sendAction("stopLog")
    }

    fun pullBandwidthEvent(callback: (BandwidthEvent) -> Unit) {
        if (bandwidthThread?.isAlive == true) return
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
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                } catch (e: Exception) {
                    Log.w("Pull bandwidth failed", e)
                    runCatching { Thread.sleep(1000) }
                }
            }
            Log.i("pullBandwidthEvent: thread stopped")
        }
        bandwidthThread = thread
        thread.start()
    }

    fun stopBandwidthPulling() {
        bandwidthThread?.interrupt()
        bandwidthThread = null
    }
}

@kotlinx.serialization.Serializable
data class Config(
    val mode: String? = null,
    val port: Int? = null,
    @kotlinx.serialization.SerialName("socks-port")
    val socksPort: Int? = null,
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
    val selectedMap: Map<String, String>,
    val hosts: Map<String, String> = emptyMap()
)

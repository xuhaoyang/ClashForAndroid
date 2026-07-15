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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class Clash(
    context: Context,
    clashDir: File,
    controllerPath: File,
    listener: (ProcessEvent) -> Unit
) {
    companion object {
        const val DEFAULT_URL_TEST_TIMEOUT = 5000
        const val DEFAULT_URL_TEST_URL = "https://www.gstatic.com/generate_204"

        @Volatile
        var protectCallback: ((Int) -> Boolean)? = null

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
            val method = json["method"]?.jsonPrimitive?.content

            if (method == "message") {
                val data = json["data"] as? JsonObject
                val type = data?.get("type")?.jsonPrimitive?.content

                when (type) {
                    "log" -> {
                        listener(ProcessEvent.STARTED)
                    }
                    "request" -> {
                        listener(ProcessEvent.STARTED)
                    }
                    "delay" -> {
                    }
                    "loaded" -> {
                    }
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

            val initParams = InitParams(
                homeDir = clashDir,
                version = 31
            )

            val setupParams = SetupParams(
                testUrl = DEFAULT_URL_TEST_URL,
                selectedMap = selected
            )

            var error: String? = null
            val lock = Object()

            GoBridge.registerCallback("_quickSetup") { result ->
                if (result != null) {
                    error = result
                    synchronized(lock) {
                        lock.notify()
                    }
                }
                GoBridge.unregisterCallback("_quickSetup")
            }

            GoBridge.callAsync {
                Core.quickSetup(
                    defaultJson.encodeToString(initParams),
                    defaultJson.encodeToString(setupParams)
                )
            }

            synchronized(lock) {
                lock.wait(15000)
            }

            if (error != null && error!!.isNotEmpty()) {
                throw IOException("Setup failed: $error")
            }

            emptyList()
        } catch (e: Exception) {
            Log.e("Load profile failed", e)
            throw IOException("Load profile failed: ${e.message}", e)
        }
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
        val modeValue = when (mode.lowercase()) {
            "rule" -> 0
            "global" -> 1
            "direct" -> 2
            else -> 0
        }
        sendAction("updateConfig", defaultJson.encodeToString(mapOf("mode" to modeValue)))
    }

    fun startUrlTest(proxies: List<String>, callback: (String, Long) -> Unit) {
        proxies.forEach { proxy ->
            val params = mapOf(
                "proxy-name" to proxy,
                "test-url" to DEFAULT_URL_TEST_URL,
                "timeout" to DEFAULT_URL_TEST_TIMEOUT.toString()
            )
            sendAction("asyncTestDelay", defaultJson.encodeToString(params)) { result ->
                try {
                    val json = lenientJson.parseToJsonElement(result) as JsonObject
                    val data = json["data"] as? JsonObject

                    if (data != null) {
                        val name = data["name"]?.jsonPrimitive?.content ?: ""
                        val value = data["value"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1
                        callback(name, value.toLong())
                    }
                } catch (e: Exception) {
                    Log.w("Url test callback failed", e)
                }
            }
        }
    }

    fun startTunDevice(fd: FileDescriptor, mtu: Int) {
        val stack = "mixed"
        val address = "172.19.0.1/30"
        val dns = "172.19.0.2"

        Log.i("Clash.startTunDevice: enter, mtu=$mtu, address=$address, dns=$dns")
        Log.i("Clash.startTunDevice: protectCallback set=${protectCallback != null}")

        val fdInt = try {
            val field = FileDescriptor::class.java.getDeclaredField("fd")
            field.isAccessible = true
            field.getInt(fd)
        } catch (e: Exception) {
            Log.e("Clash.startTunDevice: failed to get fd int", e)
            0
        }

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
            while (!Thread.currentThread().isInterrupted) {
                try {
                    val result = GoBridge.call { Core.getTotalTraffic(true) }
                    if (result != null && result.isNotEmpty()) {
                        val traffic = lenientJson.decodeFromString(Traffic.serializer(), result)
                        callback(BandwidthEvent(traffic.up + traffic.down))
                    }
                    Thread.sleep(1000)
                } catch (e: Exception) {
                    Log.w("Pull bandwidth failed", e)
                    Thread.sleep(1000)
                }
            }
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
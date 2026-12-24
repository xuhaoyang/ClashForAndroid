package com.github.kr328.clash.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.*
import com.github.kr328.clash.callback.IUrlTestCallback
import com.github.kr328.clash.core.Clash
import com.github.kr328.clash.core.event.*
import com.github.kr328.clash.core.model.GeneralPacket
import com.github.kr328.clash.core.model.ProxyPacket
import com.github.kr328.clash.core.utils.Log
import com.github.kr328.clash.core.utils.HostsParser
import java.io.File
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class ClashService : Service(), IClashEventObserver, ClashEventService.Master,
    ClashProfileService.Master, ClashEventPuller.Master {
    companion object {
        private const val STATE_PREFS = "clash_service_state"
        private const val KEY_RUNNING_INTENT = "running"
        private const val WATCHDOG_INTERVAL_MS = 3000L
        private const val WATCHDOG_MAX_FAILURES = 5
        private const val MAX_SOFT_RESTART_ATTEMPTS = 3
    }

    private val executor = Executors.newSingleThreadExecutor()

    private val eventService = ClashEventService(this)
    private lateinit var profileService: ClashProfileService
    private val settingService = ClashSettingService(this)

    private var clash: Clash? = null
    private var puller: ClashEventPuller? = null
    private lateinit var notification: ClashNotification
    @Volatile
    private var userRequestedStop = false
    @Volatile
    private var lastProfileError: String? = null
    @Volatile
    private var tunActive = false

    private val watchdogHandler = Handler(Looper.getMainLooper())
    private var watchdogFailures = 0
    private var softRestartStreak = 0
    private var lastSoftRestartAtNanos = 0L

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            try {
                val core = clash
                if (core != null && isRunningIntent &&
                    core.process.getProcessStatus() == ProcessEvent.STARTED
                ) {
                    if (core.isCoreResponsive()) {
                        watchdogFailures = 0
                    } else {
                        watchdogFailures++
                        Log.w("Core watchdog: unresponsive ($watchdogFailures/$WATCHDOG_MAX_FAILURES)")
                        if (watchdogFailures >= WATCHDOG_MAX_FAILURES) {
                            restartCoreProcess()
                            return
                        }
                    }
                }
            } catch (e: Throwable) {
                Log.w("Core watchdog error", e)
            }
            watchdogHandler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    private val clashService = object : IClashService.Stub() {
        override fun stopTunDevice() {
            tunActive = false
            clash?.stopTunDevice()
        }

        override fun setSelectProxy(proxy: String?, selected: String?) {
            require(proxy != null && selected != null)

            try {
                clash?.setSelectProxy(proxy, selected)

                this@ClashService.profileService.setCurrentProfileProxy(proxy, selected)

                sendBroadcast(Intent(Constants.CLASH_PROFILE_CHANGED_ACTION).setPackage(packageName))
            } catch (e: Exception) {
                Log.w("Set proxy failure", e)

                this@ClashService.eventService.performErrorEvent(
                    ErrorEvent(ErrorEvent.Type.SET_PROXY_SELECTED, e.toString())
                )
                sendBroadcast(Intent(Constants.CLASH_PROFILE_CHANGED_ACTION).setPackage(packageName))
            }
        }

        override fun queryGeneral(): GeneralPacket {
            return clash?.queryGeneral() ?: GeneralPacket(GeneralPacket.Ports(0, 0, 0, 0), GeneralPacket.Mode.DIRECT)
        }

        override fun queryAllProxies(): ProxyPacket {
            return try {
                clash?.let { ProxyPacket.fromRawProxy(it.queryProxies()) } ?: ProxyPacket("Unknown", emptyMap())
            } catch (e: Exception) {
                this@ClashService.eventService.performErrorEvent(
                    ErrorEvent(ErrorEvent.Type.QUERY_PROXY_FAILURE, e.toString())
                )
                ProxyPacket("Unknown", emptyMap())
            }
        }

        override fun queryProxiesJson(): String {
            return try {
                clash?.let { 
                    val raw = it.queryProxies()
                    kotlinx.serialization.json.Json.encodeToString(com.github.kr328.clash.core.model.RawProxyPacket.serializer(), raw)
                } ?: "{}"
            } catch (e: Exception) {
                this@ClashService.eventService.performErrorEvent(
                    ErrorEvent(ErrorEvent.Type.QUERY_PROXY_FAILURE, e.toString())
                )
                "{}"
            }
        }

        override fun queryModeProxies(): String {
            return try {
                clash?.queryModeProxies() ?: "{}"
            } catch (e: Exception) {
                Log.w("Query mode proxies failure", e)
                "{}"
            }
        }

        override fun startUrlTest(proxies: Array<out String>?, callback: IUrlTestCallback?) {
            require(proxies != null && callback != null)

            thread {
                try {
                    clash?.startUrlTest(proxies.toList()) { name, delay ->
                        if (name != null) {
                            callback.onResult(name, delay)
                        }
                    }
                }
                catch (e: Exception) {
                    Log.w("Url test failure", e)
                }
            }
        }

        override fun start() {
            userRequestedStop = false
            isRunningIntent = true
            watchdogFailures = 0
            try {
                clash?.process?.start()
            } catch (e: Exception) {
                Log.e("Start failure", e)

                this@ClashService.eventService.performErrorEvent(
                    ErrorEvent(ErrorEvent.Type.START_FAILURE, e.toString())
                )
            }
        }

        override fun stop() {
            userRequestedStop = true
            isRunningIntent = false
            tunActive = false
            clash?.process?.stop()
        }

        override fun setMode(mode: String?) {
            require(mode != null)
            if (clash?.process?.getProcessStatus() == ProcessEvent.STARTED) {
                clash?.setMode(mode)
            }
        }

        override fun setIPv6Enabled(enabled: Boolean) {
            if (clash?.process?.getProcessStatus() == ProcessEvent.STARTED) {
                clash?.setIPv6Enabled(enabled)
            }
        }

        override fun reloadProfile() {
            reloadProfileInternal()
        }

        override fun validateProfile(path: String?): String {
            if (path == null) return "Config path is empty"
            return try {
                clash?.validateConfig(File(path)) ?: "Clash core is not initialized"
            } catch (e: Exception) {
                Log.w("ClashService.validateProfile failed", e)
                e.message ?: "Config validation failed"
            }
        }

        override fun getLastProfileError(): String? = this@ClashService.lastProfileError

        override fun startTunDevice(fd: ParcelFileDescriptor, mtu: Int) {
            try {
                // Transfer descriptor ownership to the native TUN implementation.
                // Closing the ParcelFileDescriptor as well would double-close the
                // same fd (fdsan aborts the process).
                val rawFd = fd.detachFd()
                val core = clash
                if (core == null) {
                    ParcelFileDescriptor.adoptFd(rawFd).close()
                    error("Clash core is not initialized")
                }
                core.startTunDevice(rawFd, mtu)
                tunActive = true
                notification.setVpn(true)
                notification.show()
            } catch (e: Exception) {
                Log.e("Start tun failure", e)

                this@ClashService.eventService.performErrorEvent(
                    ErrorEvent(ErrorEvent.Type.START_FAILURE, e.toString())
                )
            }
        }

        override fun getEventService(): IClashEventService {
            return this@ClashService.eventService
        }

        override fun getProfileService(): IClashProfileService {
            return this@ClashService.profileService
        }

        override fun getSettingService(): IClashSettingService {
            return this@ClashService.settingService
        }

        override fun getCurrentProcessStatus(): ProcessEvent {
            return clash?.process?.getProcessStatus() ?: ProcessEvent.STOPPED
        }

        override fun isTunActive(): Boolean {
            return tunActive
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON ->
                    eventService.registerEventObserver(
                        ClashService::class.java.name,
                        this@ClashService,
                        intArrayOf(Event.EVENT_SPEED)
                    )
                Intent.ACTION_SCREEN_OFF ->
                    eventService.registerEventObserver(
                        ClashService::class.java.name,
                        this@ClashService,
                        intArrayOf()
                    )
            }
        }
    }

    override fun acquireEvent(event: Int) {
        if (clash?.process?.getProcessStatus() == ProcessEvent.STOPPED)
            return

        when (event) {
            Event.EVENT_SPEED ->
                puller?.startSpeedPull()
            Event.EVENT_LOG ->
                puller?.startLogPuller()
            Event.EVENT_BANDWIDTH ->
                puller?.startBandwidthPull()
        }
    }

    override fun releaseEvent(event: Int) {
        if (clash?.process?.getProcessStatus() == ProcessEvent.STOPPED)
            return

        when (event) {
            Event.EVENT_SPEED ->
                puller?.stopSpeedPull()
            Event.EVENT_LOG ->
                puller?.stopLogPull()
            Event.EVENT_BANDWIDTH ->
                puller?.stopBandwidthPull()
        }
    }

    /**
     * Persists the user's intent to keep the core running. The :clash process
     * is single-process for both ClashService and the native core, so a native
     * crash wipes all in-memory flags; this preference is what allows START_STICKY
     * to distinguish a crash from an intentional stop.
     */
    private var isRunningIntent: Boolean
        get() = getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_RUNNING_INTENT, false)
        set(value) {
            getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_RUNNING_INTENT, value)
                .apply()
        }

    /**
     * In VPN mode the core must not be restored unless the VPN interface is
     * actually established. Otherwise a stale running intent after a crash
     * leaves the core running with no TUN, while the UI would report "running".
     */
    private fun canAutoRestoreCore(): Boolean {
        val vpnMode = getSharedPreferences("application", Context.MODE_PRIVATE)
            .getString("key_proxy_mode", "vpn") != "proxy_only"
        if (vpnMode && !TunService.isVpnRunning(this)) {
            Log.w("ClashService: VPN mode without an active VPN interface, skipping core restore")
            isRunningIntent = false
            return false
        }
        return true
    }

    private fun submitGuarded(block: () -> Unit) {
        executor.submit {
            try {
                block()
            } catch (e: Throwable) {
                Log.e("Uncaught exception in core executor", e)
            }
        }
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val dir = File(filesDir, "clash")
                dir.mkdirs()
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                File(dir, "crash-jvm.log").appendText(
                    "\n===== ${System.currentTimeMillis()} on ${thread.name} =====\n$sw\n"
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun restartCoreProcess() {
        Log.e("Core watchdog: restarting :clash process to recover")
        runCatching {
            val dir = File(filesDir, "clash")
            dir.mkdirs()
            File(dir, "core_watchdog.log").appendText(
                "${System.currentTimeMillis()} core unresponsive, restarting :clash process\n"
            )
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    override fun onCreate() {
        super.onCreate()

        Log.i("ClashService.onCreate: enter")
        installCrashHandler()

        profileService = ClashProfileService(this, this)
        ensureBundledGeoData()

        try {
            clash = Clash(
                this,
                filesDir.resolve("clash"),
                cacheDir.resolve("clash_controller"),
                eventService::performProcessEvent,
                eventService::performLogEvent
            )

            clash?.let {
                puller = ClashEventPuller(it, this)
            }

            Log.i("ClashService.onCreate: Clash core initialized")
        } catch (e: Exception) {
            Log.e("ClashService.onCreate: Failed to initialize Clash core", e)
        }

        notification = ClashNotification(this)

        eventService.registerEventObserver(
            ClashService::class.java.name,
            this@ClashService,
            intArrayOf(Event.EVENT_SPEED)
        )

        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        })

        // START_STICKY restarts us with a null intent after a native crash.
        // Restore the foreground notification and core from the persisted intent.
        if (isRunningIntent && canAutoRestoreCore()) {
            Log.i("ClashService.onCreate: restoring core after unexpected termination")
            userRequestedStop = false
            notification.show()
            clash?.process?.start()
        }

        watchdogHandler.postDelayed(watchdogRunnable, WATCHDOG_INTERVAL_MS)
        Log.i("ClashService.onCreate: completed")
    }

    private fun ensureBundledGeoData() {
        try {
            val dir = File(filesDir, "clash").apply { mkdirs() }
            copyBundledAsset("geodata/geoip.metadb", File(dir, "geoip.metadb"))
            copyBundledAsset("geodata/GeoSite.dat", File(dir, "GeoSite.dat"))
            // Older builds could leave a truncated or partial MMDB under one of
            // these names after a failed download. Keep only the bundled valid DB.
            listOf("Country.mmdb", "GEOIP.metadb", "geoip.db").forEach { name ->
                File(dir, name).delete()
            }
            Log.i("ClashService.ensureBundledGeoData: GeoIP/GeoSite ready")
        } catch (e: Exception) {
            Log.w("ClashService.ensureBundledGeoData failed", e)
        }
    }

    private fun copyBundledAsset(assetPath: String, target: File) {
        val temp = File(target.parentFile, "${target.name}.bundled")
        try {
            assets.open(assetPath).use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            check(temp.length() > 0L) { "Bundled asset $assetPath is empty" }
            if (target.exists()) check(target.delete()) { "Unable to replace $target" }
            check(temp.renameTo(target)) { "Unable to install $target" }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        when (intent?.action) {
            Constants.ACTION_STOP -> {
                Log.i("ClashService.onStartCommand: stop requested")
                userRequestedStop = true
                isRunningIntent = false
                tunActive = false
                clash?.process?.stop()
                notification.cancel()
                stopSelf()
            }
            Constants.ACTION_START -> {
                Log.i("ClashService.onStartCommand: start requested")
                userRequestedStop = false
                isRunningIntent = true
                watchdogFailures = 0
                notification.show()
                clash?.process?.start()
            }
            null -> {
                // Delivered by the system when restarting a START_STICKY service
                // after a crash. Only restore if the user did not stop the core.
                if (isRunningIntent && canAutoRestoreCore()) {
                    Log.i("ClashService.onStartCommand: restoring after crash")
                    userRequestedStop = false
                    watchdogFailures = 0
                    notification.show()
                    clash?.process?.start()
                }
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return clashService
    }

    override fun onDestroy() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {}

        try {
            notification.cancel()
        } catch (_: Exception) {}

        tunActive = false
        clash?.process?.stop()

        watchdogHandler.removeCallbacks(watchdogRunnable)
        executor.shutdown()
        eventService.shutdown()

        unregisterReceiver(screenReceiver)

        super.onDestroy()
    }

    override fun onProfileChanged(event: ProfileChangedEvent?) {
        // The ClashProfileService calls preformProfileChanged(), which already
        // queues the reload below. Reacting to our own broadcast would enqueue
        // every profile reload twice.
    }

    override fun onProcessEvent(event: ProcessEvent?) {
        Log.i("ClashService.onProcessEvent: event=$event")
        when (event!!) {
            ProcessEvent.STARTED -> {
                Log.i("ClashService.onProcessEvent: STARTED, calling reloadProfile")
                watchdogFailures = 0
                notification.show()
                reloadProfileInternal()

                eventService.recastEventRequirement()
            }
            ProcessEvent.STOPPED -> {
                Log.i("ClashService.onProcessEvent: STOPPED")
                eventService.performSpeedEvent(SpeedEvent(0, 0))
                eventService.performBandwidthEvent(BandwidthEvent(0, 0))

                if (userRequestedStop) {
                    Log.i("ClashService.onProcessEvent: STOPPED by user")
                    notification.cancel()
                    stopSelf()
                } else if (isRunningIntent && canAutoRestoreCore()) {
                    Log.i("ClashService.onProcessEvent: STOPPED unexpectedly, recovering")
                    val now = System.nanoTime()
                    if (now - lastSoftRestartAtNanos > 30_000_000_000L) {
                        softRestartStreak = 0
                    }
                    lastSoftRestartAtNanos = now
                    if (softRestartStreak < MAX_SOFT_RESTART_ATTEMPTS) {
                        softRestartStreak++
                        submitGuarded { clash?.process?.start() }
                    } else {
                        restartCoreProcess()
                    }
                }
            }
        }

        sendBroadcast(Intent(Constants.CLASH_PROCESS_BROADCAST_ACTION).setPackage(packageName))
    }

    private fun reloadProfileInternal() {
        submitGuarded {
            Log.i("ClashService.reloadProfile: enter")
            lastProfileError = null
            if (clash?.process?.getProcessStatus() != ProcessEvent.STARTED) {
                Log.i("ClashService.reloadProfile: core is stopped; the active profile will load after start()")
                return@submitGuarded
            }
            val active = profileService.queryActiveProfile()
            val hosts = HostsParser.parse(settingService.customHosts).hosts

            if (active == null) {
                Log.w("ClashService.reloadProfile: no active profile")
                // Don't stop the core - keep it running so user can see error state
                // Core was already marked STARTED by ClashProcess.start()
                // Try to init core with default config so basic functionality works
                try {
                    clash?.initCoreDefault(hosts)
                    Log.i("ClashService.reloadProfile: core initialized with default config")
                    eventService.performLogEvent(
                        LogEvent(
                            LogEvent.Level.INFO,
                            "No active profile; core started with the default configuration"
                        )
                    )
                    eventService.performProfileReloadEvent(ProfileReloadEvent())
                    sendBroadcast(Intent(Constants.CLASH_PROFILE_CHANGED_ACTION).setPackage(packageName))
                } catch (e: Exception) {
                    Log.e("ClashService.reloadProfile: default init failed", e)
                    notifyProfileLoadFailure("Initialization failed: ${e.message}")
                }
                return@submitGuarded
            }

            Log.i("ClashService.reloadProfile: loading profile ${active.file}")

            try {
                val selectedProxies = profileService.queryProfileSelected(active.id)
                Log.i("reloadProfile: active profile=${active.name}, id=${active.id}, selectedProxies size=${selectedProxies.size}")
                for ((k, v) in selectedProxies) {
                    Log.i("reloadProfile: selected proxy group=$k, selected=$v")
                }

                clash?.let {
                    val remove = it.loadProfile(
                        File(active.file),
                        selectedProxies,
                        hosts
                    )

                    profileService.removeCurrentProfileProxy(remove)

                    it.setIPv6Enabled(settingService.isIPv6Enabled)
                }

                val proxyInfo = if (selectedProxies.isEmpty()) "None (will use config defaults)" else selectedProxies.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                Log.i("Profile loaded: ${active.name}, selected proxies: $proxyInfo")
                eventService.performLogEvent(
                    LogEvent(
                        LogEvent.Level.INFO,
                        "Profile loaded: ${active.name}, selected proxies: $proxyInfo"
                    )
                )

                notification.setProfile(active.name)

                eventService.performProfileReloadEvent(ProfileReloadEvent())

                sendBroadcast(Intent(Constants.CLASH_PROFILE_CHANGED_ACTION).setPackage(packageName))
            } catch (e: Exception) {
                // Don't stop the core - keep running so user sees error state
                Log.w("Load profile failure", e)
                notifyProfileLoadFailure("Failed to load profile: ${e.message ?: "Unknown"}")
            }
        }
    }

    private fun notifyProfileLoadFailure(message: String) {
        lastProfileError = message
        eventService.performErrorEvent(ErrorEvent(ErrorEvent.Type.PROFILE_LOAD, message))
        sendBroadcast(
            Intent(Constants.CLASH_PROFILE_ERROR_ACTION)
                .setPackage(packageName)
                .putExtra(Constants.CLASH_PROFILE_ERROR_MESSAGE, message)
        )
    }

    override fun onSpeedEvent(event: SpeedEvent?) {
        notification.setSpeed(event?.up ?: 0, event?.down ?: 0)
    }

    override fun preformProfileChanged() {
        eventService.performProfileChangedEvent(ProfileChangedEvent())
        if (clash?.process?.getProcessStatus() != ProcessEvent.STARTED &&
            profileService.queryActiveProfile() != null
        ) {
            // A profile import/activation can happen while the VPN/core is not
            // running. Start the core in the background so the proxy page can
            // immediately read the newly active configuration.
            Log.i("ClashService.preformProfileChanged: starting core for active profile")
            userRequestedStop = false
            clash?.process?.start()
        } else {
            reloadProfileInternal()
        }
    }

    override fun onLogPulled(event: LogEvent) {
        eventService.performLogEvent(event)
    }

    override fun onSpeedPulled(event: SpeedEvent) {
        eventService.performSpeedEvent(event)
    }

    override fun onBandwidthPulled(event: BandwidthEvent) {
        eventService.performBandwidthEvent(event)
    }

    override fun onBandwidthEvent(event: BandwidthEvent?) {}
    override fun onLogEvent(event: LogEvent?) {}
    override fun onErrorEvent(event: ErrorEvent?) {}
    override fun onProfileReloaded(event: ProfileReloadEvent?) {}
    override fun asBinder(): IBinder = object : Binder() {
        override fun queryLocalInterface(descriptor: String): IInterface? {
            return this@ClashService
        }
    }
}

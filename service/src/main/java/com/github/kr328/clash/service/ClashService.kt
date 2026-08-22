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
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class ClashService : Service(), IClashEventObserver, ClashEventService.Master,
    ClashProfileService.Master, ClashEventPuller.Master {
    private val executor = Executors.newSingleThreadExecutor()

    private val eventService = ClashEventService(this)
    private lateinit var profileService: ClashProfileService
    private val settingService = ClashSettingService(this)

    private var clash: Clash? = null
    private var puller: ClashEventPuller? = null
    private lateinit var notification: ClashNotification

    private val clashService = object : IClashService.Stub() {
        override fun stopTunDevice() {
            notification.setVpn(false)
            notification.cancel()

            clash?.stopTunDevice()
        }

        override fun setSelectProxy(proxy: String?, selected: String?) {
            require(proxy != null && selected != null)

            try {
                clash?.setSelectProxy(proxy, selected)

                this@ClashService.profileService.setCurrentProfileProxy(proxy, selected)

                sendBroadcast(Intent(Constants.CLASH_PROFILE_CHANGED_ACTION).setPackage(packageName))
            } catch (e: IOException) {
                Log.w("Set proxy failure", e)

                this@ClashService.eventService.performErrorEvent(
                    ErrorEvent(ErrorEvent.Type.SET_PROXY_SELECTED, e.toString())
                )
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
            clash?.process?.stop()
        }

        override fun setMode(mode: String?) {
            require(mode != null)
            clash?.setMode(mode)
        }

        override fun setIPv6Enabled(enabled: Boolean) {
            clash?.setIPv6Enabled(enabled)
        }

        override fun startTunDevice(fd: ParcelFileDescriptor, mtu: Int) {
            try {
                clash?.startTunDevice(fd.fd, mtu)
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

    override fun onCreate() {
        super.onCreate()

        Log.i("ClashService.onCreate: enter")

        profileService = ClashProfileService(this, this)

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

        Log.i("ClashService.onCreate: completed")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        Log.i("ClashService.onStartCommand: enter, calling process.start()")

        clash?.process?.start()

        return START_NOT_STICKY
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

        clash?.process?.stop()

        executor.shutdown()
        eventService.shutdown()

        unregisterReceiver(screenReceiver)

        super.onDestroy()
    }

    override fun onProfileChanged(event: ProfileChangedEvent?) {
        reloadProfile()
    }

    override fun onProcessEvent(event: ProcessEvent?) {
        Log.i("ClashService.onProcessEvent: event=$event")
        when (event!!) {
            ProcessEvent.STARTED -> {
                Log.i("ClashService.onProcessEvent: STARTED, calling reloadProfile")
                reloadProfile()

                eventService.recastEventRequirement()
            }
            ProcessEvent.STOPPED -> {
                Log.i("ClashService.onProcessEvent: STOPPED")
                eventService.performSpeedEvent(SpeedEvent(0, 0))
                eventService.performBandwidthEvent(BandwidthEvent(0, 0))

                notification.cancel()
                // Don't stopSelf immediately - let TunService decide whether to restart
                // Only stop if user explicitly requested stop (is_stopping flag)
                val isStopping = getSharedPreferences("clash", Context.MODE_PRIVATE)
                    .getBoolean("is_stopping", false)
                if (isStopping) {
                    Log.i("ClashService.onProcessEvent: STOPPED, user requested stop, stopping self")
                    stopSelf()
                } else {
                    Log.i("ClashService.onProcessEvent: STOPPED, keeping service alive for error reporting")
                }
            }
        }

        sendBroadcast(Intent(Constants.CLASH_PROCESS_BROADCAST_ACTION).setPackage(packageName))
    }

    private fun reloadProfile() {
        executor.submit {
            Log.i("ClashService.reloadProfile: enter")
            val active = profileService.queryActiveProfile()

            if (active == null) {
                Log.w("ClashService.reloadProfile: no active profile")
                // Don't stop the core - keep it running so user can see error state
                // Core was already marked STARTED by ClashProcess.start()
                // Try to init core with default config so basic functionality works
                try {
                    clash?.initCoreDefault()
                    Log.i("ClashService.reloadProfile: core initialized with default config")
                    eventService.performErrorEvent(ErrorEvent(ErrorEvent.Type.PROFILE_LOAD, "未选择配置文件，核心以默认配置启动"))
                    eventService.performProfileReloadEvent(ProfileReloadEvent())
                    sendBroadcast(Intent(Constants.CLASH_PROFILE_CHANGED_ACTION).setPackage(packageName))
                } catch (e: Exception) {
                    Log.e("ClashService.reloadProfile: default init failed", e)
                    eventService.performErrorEvent(ErrorEvent(ErrorEvent.Type.PROFILE_LOAD, "初始化失败: ${e.message}"))
                }
                return@submit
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
                        selectedProxies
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
                eventService.performErrorEvent(ErrorEvent(ErrorEvent.Type.PROFILE_LOAD, "配置加载失败: ${e.message ?: "Unknown"}"))
            }
        }
    }

    override fun onSpeedEvent(event: SpeedEvent?) {
        notification.setSpeed(event?.up ?: 0, event?.down ?: 0)
    }

    override fun preformProfileChanged() {
        eventService.performProfileChangedEvent(ProfileChangedEvent())
        reloadProfile()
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
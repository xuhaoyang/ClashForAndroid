package com.github.kr328.clash.service

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.VpnService
import android.os.*
import androidx.core.app.NotificationCompat
import com.github.kr328.clash.core.Clash
import com.github.kr328.clash.core.event.*
import com.github.kr328.clash.core.utils.Log
import com.github.kr328.clash.service.net.DefaultNetworkObserver
import kotlin.concurrent.thread

class TunService : VpnService(), IClashEventObserver {
    companion object {
        private const val VPN_MTU = 1500
        private const val PRIVATE_VLAN_DNS = "172.19.0.2"
        private const val PRIVATE_VLAN4_CLIENT = "172.19.0.1"
        private const val PRIVATE_VLAN6_CLIENT = "fdfe:dcba:9876::1"
        private const val CLASH_STATUS_NOTIFICATION_ID = 413
        private const val FOREGROUND_SERVICE_TYPE_DATA_SYNC = 1
    }

    private var start = true
    private var isTunStarted = false
    private lateinit var fileDescriptor: ParcelFileDescriptor
    private lateinit var clash: IClashService
    private lateinit var defaultNetworkObserver: DefaultNetworkObserver
    private lateinit var settings: ClashSettingService
    private val connection = object : ServiceConnection {
        override fun onServiceDisconnected(name: ComponentName?) {
            stopSelf()
        }

        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            Log.i("TunService.onServiceConnected: enter")
            val clash = IClashService.Stub.asInterface(
                service
            ) ?: throw NullPointerException("IClashService.Stub.asInterface returned null")

            this@TunService.clash = clash

            start = true

            try {
                clash.eventService.registerEventObserver(
                    TunService::class.java.simpleName,
                    this@TunService,
                    intArrayOf(Event.EVENT_BANDWIDTH, Event.EVENT_LOG)
                )
                Log.i("TunService.onServiceConnected: event observer registered")
            } catch (e: Exception) {
                Log.e("TunService.onServiceConnected: failed to register event observer", e)
            }

            // Trigger core startup - in VPN mode, ClashService.onStartCommand is never called
            // because ClashService is only bound via bindService, not started via
            // startForegroundService. So we must call clash.start() here to fire
            // ProcessEvent.STARTED, which triggers reloadProfile() -> quickSetup()
            // and onProcessEvent(STARTED) -> startTunDevice().
            try {
                Log.i("TunService.onServiceConnected: calling clash.start() to trigger core startup")
                clash.start()
            } catch (e: Exception) {
                Log.e("TunService.onServiceConnected: clash.start() failed", e)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        Log.i("TunService.onCreate: enter")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(CLASH_STATUS_NOTIFICATION_ID, createNotification(), FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(CLASH_STATUS_NOTIFICATION_ID, createNotification())
        }

        Log.i("TunService.onCreate: foreground service started immediately")

        if (prepare(this) != null) {
            Log.w("TunService.onCreate: VPN prepare failed, stopping")
            stopSelf()
            return
        }

        Clash.protectCallback = { fd ->
            val result = protect(fd)
            Log.i("TunService.protectCallback: fd=$fd, result=$result")
            result
        }

        settings = ClashSettingService(this)

        fileDescriptor = Builder()
            .addAddress()
            .addDnsServer(PRIVATE_VLAN_DNS)
            .addBypassApplications()
            .addBypassPrivateRoute()
            .setMtu(VPN_MTU)
            .setBlocking(false)
            .setMeteredCompat(false)
            .establish() ?: throw NullPointerException("Unable to establish VPN")

        Log.i("TunService.onCreate: VPN established, binding to ClashService")

        bindService(Intent(this, ClashService::class.java), connection, Context.BIND_AUTO_CREATE)

        defaultNetworkObserver = DefaultNetworkObserver(this) {
            setUnderlyingNetworks(it?.run { arrayOf(it) })
        }

        defaultNetworkObserver.register()
    }

    private fun createNotification(): android.app.Notification {
        val channelId = "clash_status_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                channelId,
                "Clash Status",
                android.app.NotificationManager.IMPORTANCE_MIN
            )
            getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(channel)
        }

        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification_icon)
            .setContentTitle(getString(R.string.launch_name))
            .setContentText(getString(R.string.clash_service_vpn_mode))
            .setOngoing(true)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        return Service.START_NOT_STICKY
    }

    override fun onDestroy() {
        Log.i("TunService.onDestroy: enter")

        isTunStarted = false

        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {}

        defaultNetworkObserver.unregister()

        Clash.protectCallback = null

        val wasBound = this::clash.isInitialized

        if (wasBound) {
            try {
                clash.eventService.unregisterEventObserver(TunService::class.java.simpleName)
            } catch (_: Exception) {}

            try {
                unbindService(connection)
            } catch (_: Exception) {}
        }

        thread(start = true) {
            try {
                if (this::fileDescriptor.isInitialized) {
                    fileDescriptor.close()
                }
            } catch (_: Exception) {}
        }

        super.onDestroy()
    }

    override fun onProcessEvent(event: ProcessEvent?) {
        Log.i("TunService.onProcessEvent: event=$event, start=$start")
        when (event) {
            ProcessEvent.STOPPED -> {
                val startNow = start
                start = false

                val isStopping = getSharedPreferences("clash", Context.MODE_PRIVATE)
                    .getBoolean("is_stopping", false)

                if (isStopping) {
                    Log.i("TunService.onProcessEvent: STOPPED but isStopping=true, not restarting")
                    stopSelf()
                } else if (startNow) {
                    Log.i("TunService.onProcessEvent: STOPPED, calling clash.start() to restart")
                    clash.start()
                } else {
                    Log.i("TunService.onProcessEvent: STOPPED, stopping self")
                    stopSelf()
                }
            }
            ProcessEvent.STARTED -> {
                Log.i("TunService.onProcessEvent: STARTED, waiting for profile reload before starting TUN")
            }
            else -> {
                Log.i("TunService.onProcessEvent: unhandled event=$event")
            }
        }
    }

    override fun onProfileReloaded(event: com.github.kr328.clash.core.event.ProfileReloadEvent?) {
        Log.i("TunService.onProfileReloaded: profile reloaded, isTunStarted=$isTunStarted")
        if (isTunStarted) {
            Log.i("TunService.onProfileReloaded: TUN already started, skipping")
            return
        }
        try {
            clash.startTunDevice(fileDescriptor, VPN_MTU)
            isTunStarted = true
            Log.i("TunService.onProfileReloaded: startTunDevice called successfully")
        } catch (e: Exception) {
            Log.e("TunService.onProfileReloaded: startTunDevice failed", e)
        }
    }

    private fun Builder.setMeteredCompat(isMetered: Boolean): Builder {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            setMetered(isMetered)
        return this
    }

    private fun Builder.addBypassPrivateRoute(): Builder {
        // IPv4
        if ( settings.isBypassPrivateNetwork ) {
            resources.getStringArray(R.array.bypass_private_route).forEach {
                val address = it.split("/")
                addRoute(address[0], address[1].toInt())
            }
        }
        else {
            addRoute("0.0.0.0", 0)
        }

        // IPv6
        if ( settings.isIPv6Enabled ) {

            addRoute("::", 0)
        }

        return this
    }

    private fun Builder.addBypassApplications(): Builder {
        when ( settings.accessControlMode ) {
            ClashSettingService.ACCESS_CONTROL_MODE_ALLOW_ALL -> {
                for ( app in resources.getStringArray(R.array.default_disallow_application) ) {
                    runCatching {
                        addDisallowedApplication(app)
                    }
                }
            }
            ClashSettingService.ACCESS_CONTROL_MODE_ALLOW -> {
                for ( app in (settings.accessControlApps.toSet() -
                        resources.getStringArray(R.array.default_disallow_application)) ) {
                    runCatching {
                        addAllowedApplication(app)
                    }.onFailure {
                        Log.w("Package $app not found")
                    }
                }
            }
            ClashSettingService.ACCESS_CONTROL_MODE_DISALLOW -> {
                for ( app in (settings.accessControlApps.toSet() +
                        resources.getStringArray(R.array.default_disallow_application)) ) {
                    runCatching {
                        addDisallowedApplication(app)
                    }.onFailure {
                        Log.w("Package $app not found")
                    }
                }
            }
        }

        return this
    }

    private fun Builder.addAddress(): Builder {
        addAddress(PRIVATE_VLAN4_CLIENT, 30)

        if ( settings.isIPv6Enabled )
            addAddress(PRIVATE_VLAN6_CLIENT, 126)

        return this
    }

    override fun onSpeedEvent(event: SpeedEvent?) {}
    override fun onBandwidthEvent(event: BandwidthEvent?) {}
    override fun onLogEvent(event: LogEvent?) {}
    override fun onErrorEvent(event: ErrorEvent?) {}
    override fun onProfileChanged(event: ProfileChangedEvent?) {}
    override fun asBinder(): IBinder = object : Binder() {
        override fun queryLocalInterface(descriptor: String): IInterface? {
            return this@TunService
        }
    }
}
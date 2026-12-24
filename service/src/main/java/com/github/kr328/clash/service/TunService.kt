package com.github.kr328.clash.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.IInterface
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.github.kr328.clash.core.Clash
import com.github.kr328.clash.core.event.*
import com.github.kr328.clash.core.utils.Log
import com.github.kr328.clash.service.net.DefaultNetworkObserver
import java.io.File

/**
 * Owns the Android VPN interface.
 *
 * VPN settings live in the `:clash` process and are read through AIDL only after
 * [ClashService] is connected. This is what makes access-control, IPv6 and
 * private-network changes actually visible to the process that builds the TUN.
 */
class TunService : VpnService(), IClashEventObserver {
    companion object {
        const val ACTION_STOP = Constants.ACTION_STOP
        private const val VPN_MTU = 1500
        private const val PRIVATE_VLAN_DNS = "172.19.0.2"
        private const val PRIVATE_VLAN4_CLIENT = "172.19.0.1"
        private const val PRIVATE_VLAN6_CLIENT = "fdfe:dcba:9876::1"
        private const val CLASH_STATUS_NOTIFICATION_ID = 413
        private const val EVENT_OBSERVER_ID = "tun_service_observer"
        private const val TUN_STATE_FILE = "tun_running"

        /**
         * TunService runs in the :clash process, so the UI cannot read a JVM
         * field here. A tiny file in the shared app files directory records
         * whether the VPN interface has actually been established.
         */
        fun isVpnRunning(context: Context): Boolean {
            return File(context.applicationContext.filesDir, TUN_STATE_FILE).exists()
        }

        private fun setVpnRunning(context: Context, running: Boolean) {
            val file = File(context.applicationContext.filesDir, TUN_STATE_FILE)
            if (running) {
                runCatching { file.parentFile?.mkdirs(); file.writeText(System.currentTimeMillis().toString()) }
            } else {
                runCatching { file.delete() }
            }
        }
    }

    private var start = true
    private var isTunStarted = false
    private var stopRequested = false
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var clash: IClashService? = null
    private var defaultNetworkObserver: DefaultNetworkObserver? = null
    private var ipv6Enabled = true
    private var bypassPrivateNetwork = true
    private var accessControlMode = ClashSettingService.ACCESS_CONTROL_MODE_ALLOW_ALL
    private var accessControlApps: Set<String> = emptySet()

    private val connection = object : ServiceConnection {
        override fun onServiceDisconnected(name: ComponentName?) {
            Log.w("TunService: ClashService disconnected")
            clash = null
            setVpnRunning(this@TunService, false)
            stopSelf()
        }

        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            Log.i("TunService.onServiceConnected: enter")
            val remote = service?.let { IClashService.Stub.asInterface(it) }
            if (remote == null) {
                Log.e("TunService.onServiceConnected: null binder")
                stopSelf()
                return
            }
            clash = remote

            try {
                val settings = remote.settingService
                ipv6Enabled = settings.isIPv6Enabled
                bypassPrivateNetwork = settings.isBypassPrivateNetwork
                accessControlMode = settings.accessControlMode
                accessControlApps = settings.accessControlApps.toSet()

                if (fileDescriptor == null && !establishVpn()) {
                    stopSelf()
                    return
                }

                remote.eventService.registerEventObserver(
                    EVENT_OBSERVER_ID,
                    this@TunService,
                    intArrayOf(Event.EVENT_BANDWIDTH, Event.EVENT_LOG)
                )

                if (remote.currentProcessStatus == ProcessEvent.STARTED) {
                    startTunIfNeeded()
                } else {
                    remote.start()
                }
            } catch (e: Exception) {
                Log.e("TunService.onServiceConnected: failed to start VPN", e)
                stopSelf()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.i("TunService.onCreate: enter")
        // A previous process may have died without onDestroy; clear the stale
        // marker until the TUN is really handed over to the core again.
        setVpnRunning(this, false)

        startForegroundCompat(createNotification())

        if (prepare(this) != null) {
            Log.w("TunService.onCreate: VPN permission is not available")
            stopSelf()
            return
        }

        Clash.protectCallback = { fd ->
            val result = protect(fd)
            Log.i("TunService.protectCallback: fd=$fd, result=$result")
            result
        }

        defaultNetworkObserver = DefaultNetworkObserver(this) {
            setUnderlyingNetworks(it?.let { network -> arrayOf(network) })
        }.also { it.register() }

        val bound = bindService(Intent(this, ClashService::class.java), connection, Context.BIND_AUTO_CREATE)
        if (!bound) {
            Log.e("TunService.onCreate: bindService returned false")
            stopSelf()
        }
    }

    private fun establishVpn(): Boolean {
        val builder = Builder()
            .addAddress(PRIVATE_VLAN4_CLIENT, 30)
            .addDnsServer(PRIVATE_VLAN_DNS)
            .addBypassApplications()
            .addBypassPrivateRoute()
            .setMtu(VPN_MTU)
            .setBlocking(false)
            .setMeteredCompat(false)

        if (ipv6Enabled) {
            builder.addAddress(PRIVATE_VLAN6_CLIENT, 126)
        }

        val fd = builder.establish() ?: return false
        fileDescriptor = fd
        Log.i("TunService.establishVpn: VPN established")
        return true
    }

    private fun startTunIfNeeded() {
        val service = clash ?: return
        val fd = fileDescriptor ?: return
        if (isTunStarted || stopRequested) return

        try {
            service.startTunDevice(fd, VPN_MTU)
            isTunStarted = true
            setVpnRunning(this, true)
            Log.i("TunService.startTunIfNeeded: TUN started")
        } catch (e: Exception) {
            setVpnRunning(this, false)
            Log.e("TunService.startTunIfNeeded: startTunDevice failed", e)
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                CLASH_STATUS_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(CLASH_STATUS_NOTIFICATION_ID, notification)
        }
    }

    private fun createNotification(): Notification {
        val channelId = "clash_status_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    getString(R.string.clash_service_status_channel),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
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

        if (intent?.action == ACTION_STOP) {
            Log.i("TunService.onStartCommand: stop requested")
            stopRequested = true
            start = false
            runCatching { clash?.stop() }
            val fd = fileDescriptor
            fileDescriptor = null
            runCatching { fd?.close() }
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            setVpnRunning(this, false)
            stopSelf()
        }

        // Keep the VPN service eligible for restart after a native crash in the
        // shared :clash process. The persisted tun_running flag plus the restored
        // ClashService running intent decide whether that restart is legitimate.
        return Service.START_STICKY
    }

    override fun onDestroy() {
        Log.i("TunService.onDestroy: enter")
        setVpnRunning(this, false)
        stopRequested = true
        isTunStarted = false

        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { defaultNetworkObserver?.unregister() }
        defaultNetworkObserver = null
        Clash.protectCallback = null

        val service = clash
        clash = null
        if (service != null) {
            runCatching { service.eventService.unregisterEventObserver(EVENT_OBSERVER_ID) }
            // Stopping TUN is not enough: the core itself is owned by this VPN
            // session and must release its listeners and memory as well.
            runCatching { service.stop() }
            runCatching { unbindService(connection) }
        }

        val fd = fileDescriptor
        fileDescriptor = null
        runCatching { fd?.close() }

        super.onDestroy()
    }

    override fun onProcessEvent(event: ProcessEvent?) {
        Log.i("TunService.onProcessEvent: event=$event, start=$start, stopRequested=$stopRequested")
        when (event) {
            ProcessEvent.STOPPED -> {
                isTunStarted = false
                setVpnRunning(this, false)
                if (stopRequested) {
                    stopSelf()
                    return
                }
                val canRestart = start
                start = false
                if (canRestart) {
                    runCatching { clash?.start() }
                        .onFailure { Log.e("TunService: core restart failed", it) }
                } else {
                    stopSelf()
                }
            }
            ProcessEvent.STARTED -> {
                start = true
            }
            else -> Unit
        }
    }

    override fun onProfileReloaded(event: ProfileReloadEvent?) {
        Log.i("TunService.onProfileReloaded: isTunStarted=$isTunStarted")
        startTunIfNeeded()
    }

    private fun Builder.setMeteredCompat(isMetered: Boolean): Builder {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setMetered(isMetered)
        return this
    }

    private fun Builder.addBypassPrivateRoute(): Builder {
        if (bypassPrivateNetwork) {
            resources.getStringArray(R.array.bypass_private_route).forEach { route ->
                val address = route.split("/")
                if (address.size == 2) {
                    runCatching { addRoute(address[0], address[1].toInt()) }
                }
            }
        } else {
            addRoute("0.0.0.0", 0)
        }

        if (ipv6Enabled) {
            addRoute("::", 0)
        }
        return this
    }

    private fun Builder.addBypassApplications(): Builder {
        val defaultDisallowed = resources.getStringArray(R.array.default_disallow_application).toSet()
        when (accessControlMode) {
            ClashSettingService.ACCESS_CONTROL_MODE_ALLOW_ALL -> {
                defaultDisallowed.forEach { app ->
                    runCatching { addDisallowedApplication(app) }
                }
            }
            ClashSettingService.ACCESS_CONTROL_MODE_ALLOW -> {
                (accessControlApps - defaultDisallowed).forEach { app ->
                    runCatching { addAllowedApplication(app) }
                        .onFailure { Log.w("Package $app not found") }
                }
            }
            ClashSettingService.ACCESS_CONTROL_MODE_DISALLOW -> {
                (accessControlApps + defaultDisallowed).forEach { app ->
                    runCatching { addDisallowedApplication(app) }
                        .onFailure { Log.w("Package $app not found") }
                }
            }
        }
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

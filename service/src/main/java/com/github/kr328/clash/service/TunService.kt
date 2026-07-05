package com.github.kr328.clash.service

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.VpnService
import android.os.*
import androidx.core.app.NotificationCompat
import com.github.kr328.clash.core.event.*
import com.github.kr328.clash.core.utils.Log
import com.github.kr328.clash.service.net.DefaultNetworkObserver

class TunService : VpnService(), IClashEventObserver {
    companion object {
        // from https://github.com/shadowsocks/shadowsocks-android/blob/master/core/src/main/java/com/github/shadowsocks/bg/VpnService.kt
        private const val VPN_MTU = 1500
        private const val PRIVATE_VLAN_DNS = "172.19.0.2" // sync with tun/tun.go/dnsServerAddress
        private const val PRIVATE_VLAN4_CLIENT = "172.19.0.1"
        private const val PRIVATE_VLAN6_CLIENT = "fdfe:dcba:9876::1"
    }

    private var start = true
    private lateinit var fileDescriptor: ParcelFileDescriptor
    private lateinit var clash: IClashService
    private lateinit var defaultNetworkObserver: DefaultNetworkObserver
    private lateinit var settings: ClashSettingService
    private val connection = object : ServiceConnection {
        override fun onServiceDisconnected(name: ComponentName?) {
            stopSelf()
        }

        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val clash = IClashService.Stub.asInterface(
                service
            ) ?: throw NullPointerException()

            this@TunService.clash = clash

            start = true

            clash.eventService.registerEventObserver(
                TunService::class.java.simpleName,
                this@TunService,
                intArrayOf()
            )
        }
    }

    override fun onCreate() {
        super.onCreate()

        if (prepare(this) != null) {
            stopSelf()
            return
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

        bindService(Intent(this, ClashService::class.java), connection, Context.BIND_AUTO_CREATE)

        defaultNetworkObserver = DefaultNetworkObserver(this) {
            setUnderlyingNetworks(it?.run { arrayOf(it) })
        }

        defaultNetworkObserver.register()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val serviceType = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            startForeground(1, createNotification(), serviceType)
        } else {
            startForeground(1, createNotification())
        }
    }

    private fun createNotification(): android.app.Notification {
        val channelId = "tun_vpn_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                channelId,
                "TUN VPN",
                android.app.NotificationManager.IMPORTANCE_MIN
            )
            getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(channel)
        }

        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification_icon)
            .setContentTitle(getString(R.string.launch_name))
            .setContentText(getString(R.string.clash_service_vpn_mode))
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        return Service.START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()

        try {
            stopForeground(true)
        } catch (_: Exception) {}

        try {
            clash.stopTunDevice()
        } catch (_: Exception) {}

        try {
            clash.stop()
        } catch (_: Exception) {}

        try {
            fileDescriptor.close()
        } catch (_: Exception) {}

        try {
            clash.eventService.unregisterEventObserver(TunService::class.java.simpleName)
        } catch (_: Exception) {}

        try {
            unbindService(connection)
        } catch (_: Exception) {}

        defaultNetworkObserver.unregister()
    }

    override fun onProcessEvent(event: ProcessEvent?) {
        when (event) {
            ProcessEvent.STOPPED -> {
                val startNow = start
                start = false

                val isStopping = getSharedPreferences("clash", Context.MODE_PRIVATE)
                    .getBoolean("is_stopping", false)

                if (isStopping) {
                    Log.i("STOPPED but isStopping=true, not restarting")
                    stopSelf()
                } else if (startNow) {
                    clash.start()
                } else {
                    stopSelf()
                }
            }
            ProcessEvent.STARTED -> {
                start = false
                clash.startTunDevice(fileDescriptor, VPN_MTU)
            }
            else -> {}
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
    override fun onProfileReloaded(event: ProfileReloadEvent?) {}
    override fun asBinder(): IBinder = object : Binder() {
        override fun queryLocalInterface(descriptor: String): IInterface? {
            return this@TunService
        }
    }
}
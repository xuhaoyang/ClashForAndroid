package com.github.kr328.clash

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.github.kr328.clash.utils.ServiceUtils

class ClashStartService : Service() {
    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "clash_start_service_notification_channel"
        private const val NOTIFICATION_ID = 142
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NotificationManagerCompat.from(this).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                createNotificationChannel(
                    NotificationChannel(
                        NOTIFICATION_CHANNEL_ID,
                        getString(R.string.clash_start_service_notification_channel),
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
        }

        val pending = runCatching { ServiceUtils.startProxyService(this) }.getOrNull()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_START_PROXY, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(getString(R.string.clash_start_service_notification))
            .setContentText(
                if (pending != null) getString(R.string.clash_start_service_vpn_permission_hint)
                else getString(R.string.clash_start_service_starting)
            )
            .setSmallIcon(R.drawable.ic_logo)
            .setContentIntent(contentIntent)
            .setOngoing(pending != null)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (pending != null) {
            // Keep the foreground notification alive briefly so the user can grant
            // VPN permission from it; opening the app also handles the permission.
            Handler(Looper.getMainLooper()).postDelayed({ stopSelf() }, 60_000)
        } else {
            stopSelf()
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = Binder()
}

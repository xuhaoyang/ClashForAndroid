package com.github.kr328.clash

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.github.kr328.clash.core.event.ProcessEvent
import com.github.kr328.clash.service.ClashService
import com.github.kr328.clash.service.Constants
import com.github.kr328.clash.service.IClashService
import com.github.kr328.clash.service.TunService
import com.github.kr328.clash.utils.ServiceUtils

class TileService : TileService() {
    override fun onClick() {
        val tile = qsTile ?: return
        if (tile.state == Tile.STATE_ACTIVE || currentStatus == ProcessEvent.STARTED) {
            ServiceUtils.stopProxyService(this)
            tile.state = Tile.STATE_INACTIVE
            tile.updateTile()
            return
        }

        val consentIntent = ServiceUtils.startProxyService(this)
        if (consentIntent != null) {
            // Launch the activity so its ActivityResultLauncher can receive the VPN
            // consent result and start the VPN once the user approves it.
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_PROXY, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(pendingIntent)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(launchIntent)
            }
        } else {
            tile.state = Tile.STATE_ACTIVE
            tile.updateTile()
        }
    }

    override fun onStartListening() {
        refreshTileStatus()
    }

    private fun refreshTileStatus() {
        val tile = qsTile ?: return
        tile.state = if (TunService.isVpnRunning(this) || currentStatus == ProcessEvent.STARTED) {
            Tile.STATE_ACTIVE
        } else {
            Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }

    private val clashStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshTileStatus()
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(Constants.CLASH_PROCESS_BROADCAST_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(clashStatusReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(clashStatusReceiver, filter)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(clashStatusReceiver)
    }

    private val currentStatus: ProcessEvent
        get() {
            val service = clashStatusReceiver.peekService(this, Intent(this, ClashService::class.java))
            return runCatching {
                IClashService.Stub.asInterface(service)?.currentProcessStatus
            }.getOrNull() ?: ProcessEvent.STOPPED
        }
}

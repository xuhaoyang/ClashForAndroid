package com.github.kr328.clash

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class BootCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (Intent.ACTION_BOOT_COMPLETED != intent?.action || context == null)
            return

        val prefs = context.getSharedPreferences("application", Context.MODE_PRIVATE)
        if (!prefs.getBoolean(MainApplication.KEY_START_ON_BOOT, false)) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(Intent(context, ClashStartService::class.java))
        } else {
            context.startService(Intent(context, ClashStartService::class.java))
        }
    }
}

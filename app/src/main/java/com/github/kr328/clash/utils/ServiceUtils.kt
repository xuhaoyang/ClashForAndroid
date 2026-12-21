package com.github.kr328.clash.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import com.github.kr328.clash.MainApplication
import com.github.kr328.clash.service.ClashService
import com.github.kr328.clash.service.Constants
import com.github.kr328.clash.service.TunService

object ServiceUtils {
    fun proxyMode(context: Context): String {
        return context.getSharedPreferences("application", Context.MODE_PRIVATE).getString(
            MainApplication.KEY_PROXY_MODE,
            MainApplication.PROXY_MODE_VPN
        ) ?: MainApplication.PROXY_MODE_VPN
    }

    fun isVpnMode(context: Context): Boolean = proxyMode(context) == MainApplication.PROXY_MODE_VPN

    /**
     * Starts the selected proxy mode. Returns a VPN consent intent when the user
     * still has to approve the VPN; otherwise the service has been started.
     */
    fun startProxyService(context: Context): Intent? {
        when (proxyMode(context)) {
            MainApplication.PROXY_MODE_VPN -> {
                val prepare = VpnService.prepare(context)
                if (prepare != null) {
                    return prepare.apply {
                        if (context !is Activity) {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                }
                startServiceCompat(context, Intent(context, TunService::class.java).setAction(Constants.ACTION_START))
            }
            MainApplication.PROXY_MODE_PROXY_ONLY -> {
                startForegroundServiceCompat(
                    context,
                    Intent(context, ClashService::class.java).setAction(Constants.ACTION_START)
                )
            }
        }
        return null
    }

    /**
     * Stops the running proxy. In VPN mode destroying [TunService] makes it stop
     * and unbind the core; in proxy-only mode an explicit stop command is sent.
     */
    fun stopProxyService(context: Context) {
        if (isVpnMode(context)) {
            // VpnService is also bound by the system. A plain stopService() can
            // leave it alive, so send an explicit stop command and close the TUN
            // file descriptor inside the service before stopping it.
            runCatching {
                context.startService(
                    Intent(context, TunService::class.java).setAction(Constants.ACTION_STOP)
                )
            }
            context.stopService(Intent(context, TunService::class.java))
        } else {
            runCatching {
                context.startService(
                    Intent(context, ClashService::class.java).setAction(Constants.ACTION_STOP)
                )
            }
        }
    }

    private fun startServiceCompat(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    private fun startForegroundServiceCompat(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }
}

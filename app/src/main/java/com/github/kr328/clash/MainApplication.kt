package com.github.kr328.clash

import android.app.Application
import android.content.Context
import com.github.kr328.clash.core.utils.Log
import com.github.kr328.clash.ui.theme.ThemeController

class MainApplication : Application() {
    companion object {
        const val KEY_PROXY_MODE = "key_proxy_mode"
        const val PROXY_MODE_VPN = "vpn"
        const val PROXY_MODE_PROXY_ONLY = "proxy_only"

        const val KEY_START_ON_BOOT = "key_start_on_boot"
        const val KEY_BYPASS_PRIVATE_NETWORK = "key_bypass_private_network"
        const val KEY_IPV6_SUPPORT = "key_ipv6_support"

        lateinit var instance: MainApplication
    }

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)

        instance = this
    }

    override fun onCreate() {
        super.onCreate()

        Log.i("Application started")
        ThemeController.initialize(this)
    }
}

package com.github.kr328.clash.viewmodel

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.github.kr328.clash.core.model.ProxyPacket
import com.github.kr328.clash.service.ClashService
import com.github.kr328.clash.service.IClashService
import java.util.concurrent.CopyOnWriteArrayList

object ServiceProvider {
    var service: IClashService? by mutableStateOf(null)
        private set

    var isConnected by mutableStateOf(false)
        private set

    var isBinding by mutableStateOf(false)
        private set

    var connectionError by mutableStateOf<String?>(null)
        private set

    var cachedProxyPacket: ProxyPacket? by mutableStateOf(null)

    private var serviceConnection: ServiceConnection? = null
    private var boundContext: Context? = null
    private val connectionListeners = CopyOnWriteArrayList<(Boolean) -> Unit>()

    fun addConnectionListener(listener: (Boolean) -> Unit) {
        connectionListeners.addIfAbsent(listener)
        if (isConnected) {
            listener(true)
        }
    }

    fun removeConnectionListener(listener: (Boolean) -> Unit) {
        connectionListeners.remove(listener)
    }

    private fun notifyConnectionChanged(connected: Boolean) {
        connectionListeners.forEach { it(connected) }
    }

    fun bind(context: Context) {
        if (serviceConnection != null) return

        val appContext = context.applicationContext
        boundContext = appContext
        isBinding = true
        connectionError = null

        serviceConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                service = IClashService.Stub.asInterface(binder)
                isConnected = true
                isBinding = false
                connectionError = null
                notifyConnectionChanged(true)
            }

            override fun onServiceDisconnected(name: ComponentName) {
                service = null
                isConnected = false
                notifyConnectionChanged(false)
            }

            override fun onBindingDied(name: ComponentName?) {
                service = null
                isConnected = false
                isBinding = false
                connectionError = "Binding died"
                notifyConnectionChanged(false)
            }

            override fun onNullBinding(name: ComponentName?) {
                service = null
                isConnected = false
                isBinding = false
                connectionError = "Null binding - service returned null binder"
                notifyConnectionChanged(false)
            }
        }

        try {
            val bound = appContext.bindService(
                Intent(appContext, ClashService::class.java),
                serviceConnection!!,
                Context.BIND_AUTO_CREATE
            )

            if (!bound) {
                isBinding = false
                connectionError = "bindService returned false"
            }
        } catch (e: Exception) {
            isBinding = false
            connectionError = "bindService exception: ${e.message}"
        }
    }

    fun unbind() {
        serviceConnection?.let {
            runCatching { boundContext?.unbindService(it) }
            serviceConnection = null
            service = null
            isConnected = false
            isBinding = false
            connectionError = null
            boundContext = null
            notifyConnectionChanged(false)
        }
    }
}

package com.github.kr328.clash.viewmodel

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.github.kr328.clash.core.model.ProxyPacket
import com.github.kr328.clash.core.utils.Log
import com.github.kr328.clash.service.ClashService
import com.github.kr328.clash.service.IClashService
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.min

object ServiceProvider {
    private const val MAX_RECONNECT_ATTEMPTS = 6
    private const val BASE_RECONNECT_DELAY_MS = 1000L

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
    private var currentBinder: IBinder? = null
    private var hasConnected = false
    private var reconnectAttempts = 0
    private val connectionListeners = CopyOnWriteArrayList<(Boolean) -> Unit>()
    private val reconnectHandler = Handler(Looper.getMainLooper())

    private val deathRecipient = IBinder.DeathRecipient {
        Log.w("Core service binder died, scheduling reconnect")
        handleDisconnected("Core process crashed")
    }

    private val reconnectRunnable = Runnable {
        val ctx = boundContext
        if (serviceConnection == null || ctx == null) return@Runnable
        Log.i("Reconnecting to core service (attempt ${reconnectAttempts + 1})")
        unbindInternal(clearHistory = false)
        bind(ctx)
    }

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
                currentBinder?.unlinkToDeath(deathRecipient, 0)
                currentBinder = binder
                runCatching { binder.linkToDeath(deathRecipient, 0) }
                reconnectAttempts = 0
                hasConnected = true
                reconnectHandler.removeCallbacks(reconnectRunnable)

                service = IClashService.Stub.asInterface(binder)
                isConnected = true
                isBinding = false
                connectionError = null
                notifyConnectionChanged(true)
            }

            override fun onServiceDisconnected(name: ComponentName) {
                handleDisconnected("Core service disconnected")
            }

            override fun onBindingDied(name: ComponentName?) {
                handleDisconnected("Binding died")
            }

            override fun onNullBinding(name: ComponentName?) {
                handleDisconnected("Null binding - service returned null binder")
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
                scheduleReconnect()
            }
        } catch (e: Exception) {
            isBinding = false
            connectionError = "bindService exception: ${e.message}"
            scheduleReconnect()
        }
    }

    private fun handleDisconnected(message: String) {
        currentBinder?.unlinkToDeath(deathRecipient, 0)
        currentBinder = null
        service = null
        isConnected = false
        isBinding = false
        connectionError = message
        notifyConnectionChanged(false)
        scheduleReconnect()
    }

    private fun scheduleReconnect() {
        val ctx = boundContext ?: return
        if (!hasConnected || reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) return

        reconnectHandler.removeCallbacks(reconnectRunnable)
        val delay = BASE_RECONNECT_DELAY_MS shl min(reconnectAttempts, 3)
        reconnectAttempts++
        reconnectHandler.postDelayed(reconnectRunnable, delay)
    }

    private fun unbindInternal(clearHistory: Boolean) {
        reconnectHandler.removeCallbacks(reconnectRunnable)
        serviceConnection?.let {
            runCatching { boundContext?.unbindService(it) }
            serviceConnection = null
        }
        currentBinder?.unlinkToDeath(deathRecipient, 0)
        currentBinder = null
        service = null
        isConnected = false
        isBinding = false
        connectionError = null
        if (clearHistory) {
            hasConnected = false
            reconnectAttempts = 0
            boundContext = null
            notifyConnectionChanged(false)
        }
    }

    fun unbind() {
        unbindInternal(clearHistory = true)
    }
}

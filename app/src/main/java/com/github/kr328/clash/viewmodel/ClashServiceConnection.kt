package com.github.kr328.clash.viewmodel

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.github.kr328.clash.service.ClashService
import com.github.kr328.clash.service.IClashService

class ClashServiceConnection : ViewModel() {
    var service: IClashService? by mutableStateOf(null)
        private set

    var isConnected by mutableStateOf(false)
        private set

    private var serviceConnection: ServiceConnection? = null

    fun bind(context: Context) {
        if (serviceConnection != null) return

        serviceConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                service = IClashService.Stub.asInterface(binder)
                isConnected = true
            }

            override fun onServiceDisconnected(name: ComponentName) {
                service = null
                isConnected = false
            }
        }

        context.bindService(
            android.content.Intent(context, ClashService::class.java),
            serviceConnection!!,
            Context.BIND_AUTO_CREATE
        )
    }

    fun unbind(context: Context) {
        serviceConnection?.let {
            context.unbindService(it)
            serviceConnection = null
            service = null
            isConnected = false
        }
    }
}
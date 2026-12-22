package com.github.kr328.clash.core

import android.content.Context
import com.github.kr328.clash.core.event.ProcessEvent
import com.github.kr328.clash.core.utils.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class ClashProcess(
    private val clash: Clash,
    private val listener: (ProcessEvent) -> Unit
) {
    companion object {
        private const val CONTROLLER_STATUS_PREFIX = "[CONTROLLER]"

        private val PID_PATTERN = Regex("\\[PID]\\s*(\\d+)")
        private val CONTROLLER_ERROR_PATTERN = Regex("\\[CONTROLLER] ERROR=\\{(.+)\\}")
    }

    private var isRunning = false
    private var context: Context? = null

    @Synchronized
    fun start() {
        Log.i("ClashProcess.start: enter, isRunning=$isRunning")
        if (isRunning) {
            Log.i("ClashProcess.start: already running, returning")
            return
        }

        try {
            isRunning = true
            Log.i("ClashProcess.start: firing ProcessEvent.STARTED")
            listener(ProcessEvent.STARTED)
            Log.i("Clash process started")
        } catch (e: Exception) {
            isRunning = false
            Log.e("ClashProcess.start: failed, firing STOPPED", e)
            listener(ProcessEvent.STOPPED)
            throw e
        }
    }

    @Synchronized
    fun getProcessStatus(): ProcessEvent {
        return if (isRunning)
            ProcessEvent.STARTED
        else
            ProcessEvent.STOPPED
    }

    @Synchronized
    fun stop() {
        if (!isRunning) {
            listener(ProcessEvent.STOPPED)
            return
        }

        try {
            clash.shutdown()
        } catch (e: Throwable) {
            Log.w("Shutdown clash failed", e)
        }
        try {
            GoBridge.call(timeoutMs = 3000L) {
                Core.stopTun()
                Core.forceGC()
            }
        } catch (e: Throwable) {
            Log.w("Stop tun / force GC failed", e)
        }

        isRunning = false
        listener(ProcessEvent.STOPPED)
        Log.i("Clash core stopped")
    }
}

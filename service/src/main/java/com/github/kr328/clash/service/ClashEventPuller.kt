package com.github.kr328.clash.service

import com.github.kr328.clash.core.Clash
import com.github.kr328.clash.core.event.BandwidthEvent
import com.github.kr328.clash.core.event.LogEvent
import com.github.kr328.clash.core.event.SpeedEvent
import com.github.kr328.clash.core.utils.Log
import kotlin.concurrent.thread

class ClashEventPuller(private val clash: Clash, private val master: Master) {
    interface Master {
        fun onLogPulled(event: LogEvent)
        fun onSpeedPulled(event: SpeedEvent)
        fun onBandwidthPulled(event: BandwidthEvent)
    }

    private var isLogPulling = false
    private var isSpeedPulling = false
    private var isBandwidthPulling = false

    fun startLogPuller() {
        synchronized(LogEvent::class) {
            if (isLogPulling)
                return
            isLogPulling = true
        }

        Log.i("log puller started")
        clash.pullLogsEvent {
            master.onLogPulled(it)
        }
    }

    fun startSpeedPull() {
        synchronized(SpeedEvent::class) {
            if (isSpeedPulling)
                return
            isSpeedPulling = true
        }

        Log.i("Speed puller started")
        clash.pullSpeedEvent {
            master.onSpeedPulled(it)
        }
    }

    fun startBandwidthPull() {
        synchronized(BandwidthEvent::class) {
            if (isBandwidthPulling)
                return
            isBandwidthPulling = true
        }

        Log.i("Bandwidth puller started")
        clash.pullBandwidthEvent {
            master.onBandwidthPulled(it)
        }
    }

    fun stopLogPull() {
        synchronized(LogEvent::class) {
            isLogPulling = false
            Log.i("log puller stopped")
        }
        runCatching { clash.stopLogsEvent() }
    }

    fun stopSpeedPull() {
        synchronized(SpeedEvent::class) {
            isSpeedPulling = false
            Log.i("Speed puller stopped")
        }
        clash.stopSpeedPulling()
    }

    fun stopBandwidthPull() {
        synchronized(BandwidthEvent::class) {
            isBandwidthPulling = false
            Log.i("Bandwidth puller stopped")
        }
        clash.stopBandwidthPulling()
    }
}

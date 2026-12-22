package com.github.kr328.clash.service

import com.github.kr328.clash.core.event.*
import com.github.kr328.clash.core.utils.Log
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

class ClashEventService(private val master: Master) : IClashEventService.Stub() {
    interface Master {
        fun acquireEvent(event: Int)
        fun releaseEvent(event: Int)
    }

    companion object {
        private const val TAG = "ClashEventService"
        private val EVENT_SET =
            setOf(Event.EVENT_LOG, Event.EVENT_SPEED, Event.EVENT_BANDWIDTH)
    }

    private data class EventObserverRecord(
        val observer: IClashEventObserver,
        val acquiredEvent: Set<Int>
    )

    private val observers = mutableMapOf<String, EventObserverRecord>()
    private val handler = Executors.newSingleThreadExecutor()

    @Volatile
    private var shutdown = false

    private var currentProcessEvent = ProcessEvent.STOPPED
    private var lastProfileReloadEvent: ProfileReloadEvent? = null

    private fun submitIfAlive(block: () -> Unit) {
        if (shutdown) return
        try {
            handler.submit {
                try {
                    block()
                } catch (e: Throwable) {
                    // An observer dying must not tear down the :clash process.
                    com.github.kr328.clash.core.utils.Log.e("Event dispatch failed", e)
                }
            }
        } catch (e: RejectedExecutionException) {
            // Executor was shut down between the check and submit; safe to ignore
        } catch (e: IllegalStateException) {
            // Executor was shut down; safe to ignore
        }
    }

    private fun snapshotObservers(): List<EventObserverRecord> = observers.values.toList()

    fun performProcessEvent(event: ProcessEvent) {
        submitIfAlive {
            currentProcessEvent = event

            snapshotObservers().forEach {
                it.observer.onProcessEvent(event)
            }
        }
    }

    fun performLogEvent(event: LogEvent) {
        submitIfAlive {
            snapshotObservers().forEach {
                if (it.acquiredEvent.contains(Event.EVENT_LOG))
                    it.observer.onLogEvent(event)
            }
        }
    }

    fun performSpeedEvent(event: SpeedEvent) {
        submitIfAlive {
            snapshotObservers().forEach {
                if (it.acquiredEvent.contains(Event.EVENT_SPEED))
                    it.observer.onSpeedEvent(event)
            }
        }
    }

    fun performBandwidthEvent(event: BandwidthEvent) {
        submitIfAlive {
            snapshotObservers().forEach {
                if ( it.acquiredEvent.contains(Event.EVENT_BANDWIDTH) )
                    it.observer.onBandwidthEvent(event)
            }
        }
    }

    fun performErrorEvent(event: ErrorEvent) {
        submitIfAlive {
            snapshotObservers().forEach {
                it.observer.onErrorEvent(event)
            }
        }
    }

    fun performProfileChangedEvent(event: ProfileChangedEvent) {
        submitIfAlive {
            snapshotObservers().forEach {
                it.observer.onProfileChanged(event)
            }
        }
    }

    fun performProfileReloadEvent(event: ProfileReloadEvent) {
        submitIfAlive {
            lastProfileReloadEvent = event
            snapshotObservers().forEach {
                it.observer.onProfileReloaded(event)
            }
        }
    }

    override fun unregisterEventObserver(id: String?) {
        submitIfAlive {
            require(id != null)

            observers.remove(id)

            recastEventRequirement()
        }
    }

    override fun registerEventObserver(
        id: String?,
        observer: IClashEventObserver?,
        events: IntArray?
    ) {
        submitIfAlive {
            require(id != null && observer != null && events != null)

            val initial = !observers.containsKey(id)

            observers[id] = EventObserverRecord(observer, events.toSet())

            observer.asBinder().linkToDeath({
                unregisterEventObserver(id)
            }, 0)

            recastEventRequirement()

            if (initial) {
                observer.onProcessEvent(currentProcessEvent)
                lastProfileReloadEvent?.let { observer.onProfileReloaded(it) }
            }
        }
    }

    fun shutdown() {
        shutdown = true
        handler.shutdown()
    }

    fun recastEventRequirement() {
        submitIfAlive {
            val req = snapshotObservers().flatMap {
                it.acquiredEvent
            }.toSet()
            val rel = EVENT_SET - req

            req.forEach(master::acquireEvent)
            rel.forEach(master::releaseEvent)
        }
    }
}
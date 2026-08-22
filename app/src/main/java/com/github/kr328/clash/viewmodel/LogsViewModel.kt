package com.github.kr328.clash.viewmodel

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.kr328.clash.core.event.*
import com.github.kr328.clash.service.IClashEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class LogEntry(
    val time: String,
    val level: String,
    val message: String
) {
    fun toJson(): String {
        return "{\"time\":\"${time.replace("\"", "\\\"")}\",\"level\":\"${level.replace("\"", "\\\"")}\",\"message\":\"${message.replace("\"", "\\\"")}\"}"
    }

    companion object {
        fun fromJson(json: String): LogEntry? {
            return try {
                val regex = Regex("\"time\":\"([^\"]+)\",\"level\":\"([^\"]+)\",\"message\":\"([^\"]+)\"")
                val match = regex.find(json)
                if (match != null) {
                    LogEntry(match.groupValues[1], match.groupValues[2], match.groupValues[3])
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}

class LogsViewModel : ViewModel() {
    var logs by mutableStateOf<List<LogEntry>>(emptyList())
        private set

    private var observer: IClashEventObserver? = null
    private val observerId = "compose_logs_observer_${System.currentTimeMillis()}"
    private var isListening = false
    private var context: Context? = null

    fun setContext(ctx: Context) {
        context = ctx.applicationContext
        loadLogs()
    }

    fun startListening() {
        if (isListening) return
        isListening = true

        observer = object : IClashEventObserver.Stub() {
            override fun onProcessEvent(event: ProcessEvent?) {}
            override fun onErrorEvent(event: ErrorEvent?) {}
            override fun onSpeedEvent(event: SpeedEvent?) {}
            override fun onBandwidthEvent(event: BandwidthEvent?) {}
            override fun onProfileChanged(event: ProfileChangedEvent?) {}
            override fun onProfileReloaded(event: ProfileReloadEvent?) {}

            override fun onLogEvent(event: LogEvent?) {
                event?.let {
                    val newLog = LogEntry(
                        time = java.text.SimpleDateFormat("HH:mm:ss").format(java.util.Date(event.time)),
                        level = it.level.name,
                        message = it.message
                    )
                    logs = listOf(newLog) + logs.take(199)
                    saveLogs()
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.eventService?.registerEventObserver(
                    observerId,
                    observer,
                    intArrayOf(com.github.kr328.clash.core.event.Event.EVENT_LOG)
                )
            } catch (_: Exception) {
            }
        }
    }

    fun stopListening() {
        if (!isListening) return
        isListening = false

        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.eventService?.unregisterEventObserver(observerId)
            } catch (_: Exception) {
            }
        }
        observer = null
    }

    fun clearLogs() {
        logs = emptyList()
        context?.getSharedPreferences("clash_logs", Context.MODE_PRIVATE)
            ?.edit()
            ?.putString("logs", "[]")
            ?.apply()
    }

    private fun saveLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            context?.let { ctx ->
                val json = logs.joinToString(prefix = "[", postfix = "]") { it.toJson() }
                ctx.getSharedPreferences("clash_logs", Context.MODE_PRIVATE)
                    .edit()
                    .putString("logs", json)
                    .apply()
            }
        }
    }

    private fun loadLogs() {
        context?.let { ctx ->
            val json = ctx.getSharedPreferences("clash_logs", Context.MODE_PRIVATE)
                .getString("logs", "[]") ?: "[]"
            if (json.isNotEmpty() && json != "[]") {
                val entries = json.substring(1, json.length - 1).split("},{")
                    .map { if (!it.startsWith("{")) "{${it}" else if (!it.endsWith("}")) "${it}}" else it }
                    .mapNotNull { LogEntry.fromJson(it) }
                logs = entries.take(200)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopListening()
    }
}
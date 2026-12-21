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
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date

@Serializable
data class LogEntry(
    val time: String,
    val level: String,
    val message: String
)

class LogsViewModel : ViewModel() {
    var logs by mutableStateOf<List<LogEntry>>(emptyList())
        private set

    private var observer: IClashEventObserver? = null
    private val observerId = "compose_logs_observer"
    private var isListening = false
    private var context: Context? = null
    private var connectionListener: ((Boolean) -> Unit)? = null
    private val json = Json { ignoreUnknownKeys = true }
    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss") }

    fun setContext(ctx: Context) {
        context = ctx.applicationContext
        loadLogs()
    }

    fun startListening() {
        if (isListening) return
        isListening = true
        val listener: (Boolean) -> Unit = { connected ->
            if (connected) registerObserver()
        }
        connectionListener = listener
        ServiceProvider.addConnectionListener(listener)
        if (ServiceProvider.isConnected) registerObserver()
    }

    private fun registerObserver() {
        val newObserver = object : IClashEventObserver.Stub() {
            override fun onProcessEvent(event: ProcessEvent?) {}
            override fun onErrorEvent(event: ErrorEvent?) {
                event?.let { appendLog(LogEntry(timeFormat.get()!!.format(Date()), it.type.name, it.message)) }
            }
            override fun onSpeedEvent(event: SpeedEvent?) {}
            override fun onBandwidthEvent(event: BandwidthEvent?) {}
            override fun onProfileChanged(event: ProfileChangedEvent?) {}
            override fun onProfileReloaded(event: ProfileReloadEvent?) {}

            override fun onLogEvent(event: LogEvent?) {
                event?.let {
                    appendLog(
                        LogEntry(
                            time = timeFormat.get()!!.format(Date(it.time)),
                            level = it.level.name,
                            message = it.message
                        )
                    )
                }
            }
        }
        observer = newObserver

        viewModelScope.launch(Dispatchers.IO) {
            try {
                ServiceProvider.service?.eventService?.registerEventObserver(
                    observerId,
                    newObserver,
                    intArrayOf(Event.EVENT_LOG)
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun appendLog(entry: LogEntry) {
        viewModelScope.launch(Dispatchers.Main) {
            logs = (listOf(entry) + logs).take(MAX_LOGS)
            saveLogs()
        }
    }

    fun stopListening() {
        if (!isListening) return
        isListening = false

        connectionListener?.let { ServiceProvider.removeConnectionListener(it) }
        connectionListener = null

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
        val entries = logs
        viewModelScope.launch(Dispatchers.IO) {
            context?.let { ctx ->
                ctx.getSharedPreferences("clash_logs", Context.MODE_PRIVATE)
                    .edit()
                    .putString("logs", json.encodeToString(entries))
                    .apply()
            }
        }
    }

    private fun loadLogs() {
        context?.let { ctx ->
            val raw = ctx.getSharedPreferences("clash_logs", Context.MODE_PRIVATE)
                .getString("logs", "[]") ?: "[]"
            logs = runCatching { json.decodeFromString<List<LogEntry>>(raw) }
                .getOrDefault(emptyList())
                .take(MAX_LOGS)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopListening()
    }

    companion object {
        const val MAX_LOGS = 200
    }
}

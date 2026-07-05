package com.github.kr328.clash.viewmodel

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.kr328.clash.core.event.*
import com.github.kr328.clash.service.IClashEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader

data class LogEntry(
    val time: String,
    val level: String,
    val message: String
)

class LogsViewModel : ViewModel() {
    var logs by mutableStateOf<List<LogEntry>>(emptyList())
        private set

    private var observer: IClashEventObserver? = null
    private val observerId = "compose_logs_observer_${System.currentTimeMillis()}"
    private var isListening = false
    private var logcatProcess: Process? = null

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

        loadLogcatLogs()
        startLogcatListener()
    }

    private fun loadLogcatLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val process = Runtime.getRuntime().exec("logcat -d -t 50 --format=threadtime")
                val reader = BufferedReader(InputStreamReader(process.inputStream))
                val logcatLogs = mutableListOf<LogEntry>()

                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    line?.let {
                        val parts = it.split(" ", limit = 6)
                        if (parts.size >= 6) {
                            val time = "${parts[1]} ${parts[2].substringBefore('.')}"
                            val pid = parts[3]
                            val tid = parts[4]
                            val level = parts[5].take(1)
                            val message = it.substring(it.indexOf(level) + 2)

                            val displayLevel = when (level) {
                                "W" -> "WARNING"
                                "E" -> "ERROR"
                                "D" -> "DEBUG"
                                "V" -> "VERBOSE"
                                else -> "INFO"
                            }

                            logcatLogs.add(LogEntry(time, displayLevel, message))
                        }
                    }
                }
                reader.close()

                if (logcatLogs.isNotEmpty()) {
                    logs = logcatLogs.reversed() + logs.take(150)
                }
            } catch (e: Exception) {
                Log.e("LogsViewModel", "Failed to load logcat", e)
            }
        }
    }

    private fun startLogcatListener() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                logcatProcess = Runtime.getRuntime().exec("logcat --format=threadtime")
                val reader = BufferedReader(InputStreamReader(logcatProcess?.inputStream))

                var line: String? = null
                while (isListening && reader.readLine().also { line = it } != null) {
                    line?.let {
                        val parts = it.split(" ", limit = 6)
                        if (parts.size >= 6) {
                            val time = "${parts[1]} ${parts[2].substringBefore('.')}"
                            val level = parts[5].take(1)
                            val message = it.substring(it.indexOf(level) + 2)

                            val displayLevel = when (level) {
                                "W" -> "WARNING"
                                "E" -> "ERROR"
                                "D" -> "DEBUG"
                                "V" -> "VERBOSE"
                                else -> "INFO"
                            }

                            val newLog = LogEntry(time, displayLevel, message)
                            logs = listOf(newLog) + logs.take(199)
                        }
                    }
                }
                reader.close()
            } catch (e: Exception) {
                Log.e("LogsViewModel", "Logcat listener error", e)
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

        logcatProcess?.destroy()
        logcatProcess = null
    }

    fun clearLogs() {
        logs = emptyList()
    }

    override fun onCleared() {
        super.onCleared()
        stopListening()
    }
}
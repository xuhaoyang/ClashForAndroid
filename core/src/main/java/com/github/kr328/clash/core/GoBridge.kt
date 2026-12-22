package com.github.kr328.clash.core

import android.os.Handler
import android.os.HandlerThread
import com.github.kr328.clash.core.utils.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

object GoBridge {
    private const val DEFAULT_CALL_TIMEOUT_MS = 10_000L
    private const val POLL_INTERVAL_MS = 100L

    private val goThread = HandlerThread("GoThread").apply { start() }
    private val goHandler = Handler(goThread.looper)

    private val callbacks = ConcurrentHashMap<String, (String?) -> Unit>()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var nativeLoaded = false

    @Volatile
    private var lastPollSuccessNanos = System.nanoTime()

    /** Elapsed time since the last successful native poll, in nanoseconds. */
    val lastPollSuccessAgeNanos: Long
        get() = System.nanoTime() - lastPollSuccessNanos

    init {
        goHandler.post {
            nativeLoaded = runCatching { System.loadLibrary("core") }
                .onFailure { Log.e("Failed to load libcore", it) }
                .isSuccess
        }
        startPolling()
    }

    fun <T> call(timeoutMs: Long = DEFAULT_CALL_TIMEOUT_MS, block: () -> T): T {
        val future = CompletableFuture<T>()
        goHandler.post {
            try {
                future.complete(block())
            } catch (e: Throwable) {
                // Capture Throwable so a native Error never escapes HandlerThread
                // and kills the :clash process.
                future.completeExceptionally(e)
            }
        }
        return try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            future.cancel(true)
            throw IOException("Timed out waiting for native core ($timeoutMs ms)", e)
        } catch (e: Exception) {
            throw e.cause ?: e
        }
    }

    fun callAsync(block: () -> Unit) {
        goHandler.post {
            try {
                block()
            } catch (e: Throwable) {
                Log.e("Uncaught exception in GoThread", e)
            }
        }
    }

    fun registerCallback(actionId: String, callback: (String?) -> Unit) {
        callbacks[actionId] = callback
    }

    fun unregisterCallback(actionId: String) {
        callbacks.remove(actionId)
    }

    private fun startPolling() {
        val pollingRunnable = object : Runnable {
            override fun run() {
                try {
                    if (nativeLoaded) {
                        val results = Core.pollResults()
                        lastPollSuccessNanos = System.nanoTime()
                        if (!results.isNullOrEmpty()) {
                            val pendingResults = json.decodeFromString<List<PendingResult>>(results)
                            for (result in pendingResults) {
                                val callback = callbacks[result.actionId] ?: continue
                                try {
                                    callback(result.data)
                                } catch (e: Throwable) {
                                    Log.w("Callback ${result.actionId} failed", e)
                                }
                            }
                        }
                    }
                } catch (e: Throwable) {
                    Log.w("Poll results failed", e)
                } finally {
                    // Always reschedule: a failed poll must not stop the result pump.
                    goHandler.postDelayed(this, POLL_INTERVAL_MS)
                }
            }
        }
        goHandler.post(pollingRunnable)
    }

    @Serializable
    private data class PendingResult(
        val actionId: String,
        val data: String
    )
}

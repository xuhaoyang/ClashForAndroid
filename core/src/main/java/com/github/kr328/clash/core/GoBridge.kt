package com.github.kr328.clash.core

import android.os.Handler
import android.os.HandlerThread
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

object GoBridge {
    private val goThread = HandlerThread("GoThread").apply { start() }
    private val goHandler = Handler(goThread.looper)

    private val callbacks = ConcurrentHashMap<String, (String?) -> Unit>()
    private val json = Json { ignoreUnknownKeys = true }

    init {
        goHandler.post {
            System.loadLibrary("core")
        }
        startPolling()
    }

    fun <T> call(block: () -> T): T {
        val future = CompletableFuture<T>()
        goHandler.post {
            try {
                future.complete(block())
            } catch (e: Exception) {
                future.completeExceptionally(e)
            }
        }
        return try {
            future.get()
        } catch (e: Exception) {
            throw e.cause ?: e
        }
    }

    fun callAsync(block: () -> Unit) {
        goHandler.post(block)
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
                    val results = Core.pollResults()
                    if (results != null && results.isNotEmpty()) {
                        val pendingResults = json.decodeFromString<List<PendingResult>>(results)
                        for (result in pendingResults) {
                            val callback = callbacks[result.actionId]
                            callback?.invoke(result.data)
                        }
                    }
                } catch (e: Exception) {
                }
                goHandler.postDelayed(this, 100)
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
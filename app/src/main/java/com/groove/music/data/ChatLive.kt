package com.groove.music.data

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.*
import java.util.concurrent.TimeUnit

private val sockets by lazy {
    OkHttpClient.Builder().followRedirects(false).pingInterval(25, TimeUnit.SECONDS).build()
}

private fun events(request: Request) = callbackFlow {
    val startup = launch { delay(15000); close() }
    val socket = sockets.newWebSocket(request, object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            if (text == "ready") startup.cancel()
            if (!trySend(text).isSuccess) close()
        }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { close() }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { close() }
    })
    awaitClose { startup.cancel(); socket.cancel() }
}

internal fun relevantEvent(event: String, thread: String?): Boolean =
    event == "ready" || if (thread == null) !event.startsWith("typing:")
    else event.substringAfter(':', "") == thread

// Both coroutines run on the screen scope. Coalesce bursts during HTTP fetches.
// A fresh subscription always reconciles the latest page, including missed deletes.
internal suspend fun GrooveApi.watchChat(
    thread: String?,
    pollDelay: (Int) -> Long,
    localChanges: kotlinx.coroutines.flow.Flow<Unit>? = null,
    refresh: suspend (full: Boolean) -> Boolean,
) = coroutineScope {
    val wake = Channel<Unit>(Channel.CONFLATED)
    if (localChanges != null) launch { localChanges.collect { wake.trySend(Unit) } }
    var live = false
    var full = true
    launch {
        var backoff = 2000L
        while (isActive) {
            try {
                events(chatSocketRequest()).collect { event ->
                    if (event == "ready") {
                        live = true
                        backoff = 2000L
                    }
                    if (relevantEvent(event, thread)) {
                        if (event == "ready" || event.startsWith("change:")) full = true
                        wake.trySend(Unit)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ApiException && e.status in listOf(404, 405, 503)) backoff = 120000L
            } finally {
                if (live) {
                    live = false
                    full = true
                    wake.trySend(Unit)
                }
            }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(120000L)
        }
    }
    var failures = 0
    var ticks = 0
    var lastStart = 0L
    while (isActive) {
        // One bounded refresh per burst. Preserve change/delete events during the wait.
        if (lastStart != 0L) {
            val elapsed = android.os.SystemClock.elapsedRealtime() - lastStart
            delay((PlaybackPriority.chatGapMs() - elapsed).coerceAtLeast(0L))
            wake.tryReceive()
        }
        lastStart = android.os.SystemClock.elapsedRealtime()
        val reconcile = full || (!live && ticks % 8 == 0)
        full = false
        if (refresh(reconcile)) {
            failures = 0
            ticks++
        } else {
            full = true
            failures++
        }
        if (live && failures == 0) wake.receive()
        else withTimeoutOrNull(PlaybackPriority.pollMs(pollDelay(failures))) { wake.receive() }
    }
}

package com.groove.music.data

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Written by Media3 on its application thread. Never query ExoPlayer from FCM or IO. */
internal object PlaybackPriority {
    @Volatile var active = false
    @Volatile var buffering = false

    @Volatile private var lowReserve = false
    val protectAudio get() = buffering || (active && lowReserve)

    // Compare playable wall time, including at 2x. Use separate low/high watermarks
    // so downloads don't repeatedly start and stop around a single threshold.
    fun observe(playing: Boolean, waiting: Boolean, aheadMs: Long, speed: Float) {
        val playableMs = aheadMs / speed.coerceAtLeast(0.25f)
        lowReserve = waiting || (playing && playableMs < if (lowReserve) 16_000 else 8_000)
        active = playing || waiting
        buffering = waiting
    }

    suspend fun yieldForAudio(maxWaitMs: Long) {
        if (!protectAudio) return
        kotlinx.coroutines.withTimeoutOrNull(maxWaitMs) {
            while (protectAudio) kotlinx.coroutines.delay(200)
        }
    }

    fun downloadDelayMs(bytes: Int): Long {
        if (!active || bytes <= 0) return 0
        val kib = if (protectAudio) 8 else 256
        return (bytes * 1000L / (kib * 1024)).coerceAtLeast(1)
    }

    fun chatGapMs() = when {
        protectAudio -> 850L
        active -> 400L
        else -> 150L
    }

    fun pollMs(normal: Long) = maxOf(normal, when {
        protectAudio -> 6000L
        active -> 3000L
        else -> 1500L
    })
}

// Keep authentication and offline guards but never share a congested HTTP/2 socket
// or dispatcher cancellation with image loads, uploads or chat.
internal fun audioTransport(base: OkHttpClient): OkHttpClient = base.newBuilder()
    .dispatcher(Dispatcher())
    .connectionPool(ConnectionPool(2, 3, TimeUnit.MINUTES))
    .connectTimeout(7, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .build()

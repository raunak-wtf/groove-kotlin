package com.groove.music.data

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Written by Media3 on its application thread. Never query ExoPlayer from FCM or IO. */
internal object PlaybackPriority {
    @Volatile var active = false
    @Volatile var buffering = false

    fun chatGapMs() = when {
        buffering -> 850L
        active -> 400L
        else -> 150L
    }

    fun pollMs(normal: Long) = maxOf(normal, when {
        buffering -> 6000L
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

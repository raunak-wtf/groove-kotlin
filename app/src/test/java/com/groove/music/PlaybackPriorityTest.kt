package com.groove.music

import com.groove.music.data.PlaybackPriority
import com.groove.music.data.audioTransport
import com.groove.music.playback.ResumeInput
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.*
import kotlinx.coroutines.async
import okhttp3.*
import org.junit.Assert.*
import org.junit.Test

class PlaybackPriorityTest {
    @Test fun chatRefreshPacingPreservesBackoff() {
        try {
            PlaybackPriority.active = true
            assertEquals(3000L, PlaybackPriority.pollMs(900))
            PlaybackPriority.buffering = true
            assertEquals(6000L, PlaybackPriority.pollMs(900))
            assertEquals(12000L, PlaybackPriority.pollMs(12000))
            assertTrue(PlaybackPriority.chatGapMs() >= 800)
        } finally {
            PlaybackPriority.active = false
            PlaybackPriority.buffering = false
        }
    }

    @Test fun audioContinuesDuringBlockedChatAndDispatcherCancellation() {
        val bytes = ByteArray(1024*1024) { (it % 251).toByte() }
        val pool = Executors.newCachedThreadPool()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val chatReady = CountDownLatch(8)
        val release = CountDownLatch(1)
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        server.executor = pool
        server.createContext("/chat") { req ->
            chatReady.countDown()
            release.await(10, TimeUnit.SECONDS)
            req.close()
        }
        server.createContext("/audio") { req ->
            req.responseHeaders.add("Content-Type","audio/mpeg")
            req.sendResponseHeaders(200,bytes.size.toLong())
            req.responseBody.use {
                it.write(bytes,0,65536)
                it.flush()
                started.countDown()
                resume.await(10,TimeUnit.SECONDS)
                it.write(bytes,65536,bytes.size-65536)
            }
        }
        server.start()
        val base = OkHttpClient()
        val audio = audioTransport(base)
        fun request(path:String) = Request.Builder().url("http://127.0.0.1:${server.address.port}/$path").build()
        try {
            assertNotSame(base.connectionPool,audio.connectionPool)
            assertNotSame(base.dispatcher,audio.dispatcher)
            repeat(8) { pool.submit { runCatching { base.newCall(request("chat")).execute().close() } } }
            assertTrue(chatReady.await(5,TimeUnit.SECONDS))
            val received = pool.submit<ByteArray> {
                ResumeInput(0,-1) { offset ->
                    assertEquals(0L,offset)
                    audio.newCall(request("audio")).execute()
                }.use { it.readBytes() }
            }
            assertTrue(started.await(5,TimeUnit.SECONDS))
            base.dispatcher.cancelAll()
            resume.countDown()
            assertArrayEquals(bytes,received.get(5,TimeUnit.SECONDS))
        } finally {
            release.countDown()
            resume.countDown()
            server.stop(0)
            pool.shutdownNow()
            audio.connectionPool.evictAll()
            base.connectionPool.evictAll()
        }
    }

    @Test fun slowsTransfersBeforeStallingAndWaitsForSafeReserve() {
        try {
            PlaybackPriority.observe(true, false, 30_000, 1f)
            assertFalse(PlaybackPriority.protectAudio)
            val healthy = PlaybackPriority.downloadDelayMs(8192)
            PlaybackPriority.observe(true, false, 7_999, 1f)
            assertTrue(PlaybackPriority.protectAudio)
            assertFalse(PlaybackPriority.buffering)
            assertTrue(PlaybackPriority.downloadDelayMs(8192) > healthy)
            assertEquals(6_000L, PlaybackPriority.pollMs(500))
            PlaybackPriority.observe(true, false, 12_000, 1f)
            assertTrue(PlaybackPriority.protectAudio)
            PlaybackPriority.observe(true, false, 16_000, 1f)
            assertFalse(PlaybackPriority.protectAudio)
            PlaybackPriority.observe(true, false, 15_000, 2f)
            assertTrue(PlaybackPriority.protectAudio)
            PlaybackPriority.observe(false, false, 0, 1f)
            assertFalse(PlaybackPriority.protectAudio)
            assertEquals(0L, PlaybackPriority.downloadDelayMs(8192))
        } finally {
            PlaybackPriority.observe(false, false, 0, 1f)
        }
    }

    @Test fun deferredTransfersResumeWhenAudioRecovers() = kotlinx.coroutines.runBlocking {
        try {
            PlaybackPriority.observe(false, true, 0, 1f)
            val deferred = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                PlaybackPriority.yieldForAudio(5000)
            }
            assertFalse(deferred.isCompleted)
            PlaybackPriority.observe(true, false, 19_000, 1f)
            kotlinx.coroutines.withTimeout(1500) { deferred.await() }
        } finally {
            PlaybackPriority.observe(false, false, 0, 1f)
        }
    }
}

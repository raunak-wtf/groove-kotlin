package com.groove.music

import com.groove.music.data.PlaybackPriority
import com.groove.music.data.audioTransport
import com.groove.music.playback.ResumeInput
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.*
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
}

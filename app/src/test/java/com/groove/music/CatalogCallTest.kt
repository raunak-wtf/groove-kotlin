package com.groove.music

import com.groove.music.data.readCatalogBody
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogCallTest {
    @Test fun abandonedSearchCancelsInFlightCall() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor {
            started.countDown()
            release.await(5, TimeUnit.SECONDS)
            throw IOException("stopped")
        }.build()
        val call = client.newCall(Request.Builder().url("https://example.invalid/").build())
        try {
            val job = launch(start = CoroutineStart.UNDISPATCHED) { call.readCatalogBody() }
            assertTrue(started.await(3, TimeUnit.SECONDS))
            job.cancelAndJoin()
            assertTrue(call.isCanceled())
        } finally {
            release.countDown()
            client.dispatcher.executorService.shutdown()
        }
    }
}

package com.groove.music

import com.groove.music.data.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class ChatMediaCacheTest {
    @Test fun repeatViewsReuseCiphertextOnlyInsideTheSameAccount() = runBlocking {
        val root = Files.createTempDirectory("groove-media-test").toFile()
        try {
            val key = newChatKey()
            val text = "unique-photo-data"
            val raw = ByteArrayOutputStream()
            privateStream(key).newEncryptingStream(raw,"GrooveFile1".toByteArray()).use { it.write(text.toByteArray()) }
            var requests = 0
            val client = OkHttpClient.Builder().addInterceptor {
                requests++
                Response.Builder().request(it.request()).protocol(Protocol.HTTP_1_1).code(200)
                    .message("OK").body(raw.toByteArray().toResponseBody()).build()
            }.build()
            val cache = ChatMediaCache(root,client)
            val file = ChatAttachment("id","photo","image/png",text.length.toLong(),key)
            val target = File(root,"view")
            for (owner in listOf("alice","alice","bob")) {
                cache.open(owner, "https://example.invalid/photo", file, target)
                assertEquals(text, target.readText())
                target.delete()
            }
            assertEquals(2,requests)
            assertTrue(root.walk().filter { it.isFile }.all { it.readBytes().contentEquals(raw.toByteArray()) })
        } finally { root.deleteRecursively() }
    }
}

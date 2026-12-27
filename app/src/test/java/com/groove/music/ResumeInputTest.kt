package com.groove.music

import com.groove.music.playback.ResumeInput
import java.io.IOException
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer
import okio.BufferedSource
import org.junit.Assert.*
import org.junit.Test

class ResumeInputTest {
    private fun response(bytes: ByteArray, span: String? = null, declared: Long = bytes.size.toLong()): Response {
        val body = object : ResponseBody() {
            private val data = Buffer().write(bytes)
            override fun contentType() = "audio/mpeg".toMediaType()
            override fun contentLength() = declared
            override fun source(): BufferedSource = data
        }
        return Response.Builder().request(Request.Builder().url("https://example.org/song").build())
            .protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body)
            .apply { if (span != null) header("X-Groove-Range", span) }.build()
    }

    @Test fun resumesWithoutReplayingTheIntro() {
        val source = ByteArray(128000) { (it % 241).toByte() }
        val seen = mutableListOf<Long>()
        ResumeInput(0, -1) { position ->
            seen.add(position)
            if (position == 0L) response(source.copyOf(93000), declared = source.size.toLong())
            else response(source.copyOfRange(93000, source.size), "bytes 93000-127999/128000")
        }.use { assertArrayEquals(source, it.readBytes()) }
        assertEquals(listOf(0L, 93000L), seen)
    }

    @Test fun oldProxyReturnsWholeChunkedTrackOnSeek() {
        val source = ByteArray(128000) { (it % 233).toByte() }
        ResumeInput(93000, 4096) { response(source, declared = -1) }.use {
            assertArrayEquals(source.copyOfRange(93000, 97096), it.readBytes())
        }
    }

    @Test fun refusesIncorrectStart() {
        assertThrows(IOException::class.java) {
            ResumeInput(2000, -1) { response(ByteArray(4000), "bytes 0-3999/4000") }
        }
    }

    @Test fun recoversAcrossFourSeparatedTruncations() {
        val bytes = ByteArray(1048587) { (it % 241).toByte() }
        ResumeInput(0, -1) { offset ->
            val from = offset.toInt()
            val end = minOf(from + 262144, bytes.size)
            response(bytes.copyOfRange(from, end), "bytes $from-${bytes.lastIndex}/${bytes.size}",
                (bytes.size - from).toLong())
        }.use { assertArrayEquals(bytes, it.readBytes()) }
    }

    @Test fun socketTimeoutDuringRecoveryDoesNotSkipOrRepeatAudio() {
        val bytes = ByteArray(320_000) { (it % 173).toByte() }
        val offsets = mutableListOf<Long>()
        ResumeInput(0,-1) { offset ->
            offsets += offset
            when (offsets.size) {
                1 -> response(bytes.copyOf(93_500), declared = bytes.size.toLong())
                2 -> throw java.net.SocketTimeoutException("Wi-Fi switch")
                else -> response(bytes.copyOfRange(offset.toInt(),bytes.size), "bytes $offset-${bytes.lastIndex}/${bytes.size}")
            }
        }.use { assertArrayEquals(bytes, it.readBytes()) }
        assertEquals(listOf(0L, 93500L, 93500L), offsets)
    }
}

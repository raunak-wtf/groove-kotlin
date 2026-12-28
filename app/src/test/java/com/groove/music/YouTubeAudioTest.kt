package com.groove.music

import com.groove.music.data.*
import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class YouTubeAudioTest {
    private val id = "abcdefghijk"
    private val track = YouTubeTrack(id, "From search", "Channel", "3:04")
    private fun response(bytes: Int, host: String = "media.googlevideo.com") = """
        {"playabilityStatus":{"status":"OK"},
          "videoDetails":{"videoId":"$id","title":"From media","lengthSeconds":"184","author":"Artist"},
          "streamingData":{"adaptiveFormats":[
              {"itag":140,"url":"https://$host/audio","bitrate":128000,"mimeType":"audio/mp4; codecs=aac","contentLength":"$bytes"},
              {"itag":1,"url":"https://$host/movie","bitrate":990000,"mimeType":"video/mp4","contentLength":"100"},
              {"itag":2,"url":"https://$host/protected","bitrate":250000,"drmFamilies":["test"],"mimeType":"audio/mp4","contentLength":"100"},
              {"itag":3,"mimeType":"audio/webm","bitrate":256000,"contentLength":"100"}
          ]}}
    """.trimIndent()

    @Test fun stableIdsAndDirectAudioOnly() {
        val song = track.asSong()
        assertEquals("yt:$id", song.id)
        assertEquals(id, song.youtubeId)
        assertEquals(184000L, song.durationMs)
        val format = YouTubeAudio.parse(id, response(65536))
        assertEquals(140, format.itag)
        assertEquals("From media", format.metadata(song).title)
        assertEquals("Artist", format.metadata(song).primaryArtist.name)
        assertNull(song.copy(id = "normal").youtubeId)
        assertThrows(YouTubeUnavailable::class.java) { YouTubeAudio.parse(id, response(44, "media.googlevideo.com.test")) }
        assertThrows(YouTubeUnavailable::class.java) { YouTubeAudio.parse(id, response(44).replace("\"OK\"", "\"LOGIN_REQUIRED\"")) }
        assertThrows(YouTubeUnavailable::class.java) { YouTubeAudio.parse("other", response(44)) }
    }

    private fun part(data: ByteArray, range: String, status: Int = 206) = Response.Builder()
        .protocol(Protocol.HTTP_1_1).code(status).message("fixture")
        .request(Request.Builder().url("https://media.googlevideo.com/audio").build())
        .header("Content-Range", range).body(data.toResponseBody("audio/mp4".toMediaType())).build()

    @Test fun normalTargets128AndHighSelectsHighestBitrate() {
        val payload = """
            {"playabilityStatus":{"status":"OK"},
              "videoDetails":{"videoId":"$id","title":"Quality","lengthSeconds":"200","author":"Artist"},
              "streamingData":{"adaptiveFormats":[
                  {"itag":140,"url":"https://media.googlevideo.com/140","bitrate":128000,"mimeType":"audio/mp4; codecs=aac","contentLength":"1000"},
                  {"itag":251,"url":"https://media.googlevideo.com/251","bitrate":160000,"mimeType":"audio/webm; codecs=opus","contentLength":"1200"},
                  {"itag":141,"url":"https://media.googlevideo.com/141","bitrate":256000,"mimeType":"audio/mp4; codecs=aac","contentLength":"1900"}
              ]}}
        """.trimIndent()
        assertEquals(140, YouTubeAudio.parse(id, payload, YouTubeQuality.NORMAL).itag)
        assertEquals(141, YouTubeAudio.parse(id, payload, YouTubeQuality.HIGH).itag)
    }

    @Test fun normalQualityFallsBackWhenMp4IsMissing() {
        val payload = """
            {"playabilityStatus":{"status":"OK"},
              "videoDetails":{"videoId":"$id","title":"Fallback","lengthSeconds":"200","author":"Artist"},
              "streamingData":{"adaptiveFormats":[
                  {"itag":249,"url":"https://media.googlevideo.com/249","bitrate":50000,"mimeType":"audio/webm; codecs=opus","contentLength":"500"},
                  {"itag":251,"url":"https://media.googlevideo.com/251","bitrate":160000,"mimeType":"audio/webm; codecs=opus","contentLength":"1200"},
                  {"itag":774,"url":"https://media.googlevideo.com/774","bitrate":256000,"mimeType":"audio/webm; codecs=opus","contentLength":"1900"}
              ]}}
        """.trimIndent()
        assertEquals(251, YouTubeAudio.parse(id, payload, YouTubeQuality.NORMAL).itag)
        assertEquals(774, YouTubeAudio.parse(id, payload, YouTubeQuality.HIGH).itag)
    }

    @Test fun switchingQualityKeepsSeparateFormatAndPrefixCaches() {
        val requests = mutableListOf<YouTubeQuality>()
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            val marker = chain.request().url.pathSegments.last().toInt().toByte()
            part(ByteArray(32) { marker }, "bytes 0-31/32")
        }.build()
        val audio = YouTubeAudio(client) { _, _, _, quality ->
            requests += quality
            val format = YouTubeAudio.parse(id, response(32))
            val marker = if (quality == YouTubeQuality.HIGH) 2 else 1
            format.copy(itag = marker, url = format.url.newBuilder().addPathSegment(marker.toString()).build())
        }
        for (tier in listOf(YouTubeQuality.NORMAL, YouTubeQuality.HIGH, YouTubeQuality.NORMAL)) {
            audio.open(id, 3, 11, tier).use { stream ->
                val expected = if (tier == YouTubeQuality.HIGH) 2 else 1
                assertEquals(expected, stream.format.itag)
                assertArrayEquals(ByteArray(11) { expected.toByte() }, stream.readBytes())
            }
        }
        assertEquals(listOf(YouTubeQuality.NORMAL, YouTubeQuality.HIGH), requests)
    }

    @Test fun refreshesExpiredStreamAtSameOffsetWithoutDuplicatingPrefix() {
        var resolutions = 0
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            when (chain.request().header("Range")) {
                "bytes=0-65535" -> part(ByteArray(65536) { 1 }, "bytes 0-65535/65540")
                "bytes=65536-65539" -> if (resolutions == 1) part(byteArrayOf(), "", 403)
                    else part(ByteArray(4) { 2 }, "bytes 65536-65539/65540")
                else -> error("Unexpected range")
            }
        }.build()
        val audio = YouTubeAudio(client) { _, _, _, tier ->
            assertEquals(YouTubeQuality.HIGH, tier)
            resolutions++
            YouTubeAudio.parse(id, response(65540))
        }
        audio.open(id, 65534, 6, YouTubeQuality.HIGH).use {
            assertArrayEquals(byteArrayOf(1, 1, 2, 2, 2, 2), it.readBytes())
        }
        assertEquals(2, resolutions)
    }

    @Test fun cappedRangesContinueWithoutRepeatingBytes() {
        val bytes = ByteArray(16) { it.toByte() }
        val format = YouTubeAudio.parse(id, response(bytes.size))
        val offsets = mutableListOf<Long>()
        AudioInput(format, 2, 11) { first, requested, _ ->
            offsets += first
            val end = minOf(first + 3, requested)
            part(bytes.copyOfRange(first.toInt(), end.toInt() + 1), "bytes $first-$end/16")
        }.use { assertArrayEquals(bytes.copyOfRange(2, 13), it.readBytes()) }
        assertEquals(listOf(2L, 6L, 10L), offsets)
    }

    @Test fun staleRefreshCannotPoisonNextPlay() {
        var resolutions = 0
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            when (chain.request().header("Range")) {
                "bytes=0-65535" -> part(ByteArray(65536) { resolutions.toByte() }, "bytes 0-65535/65540")
                else -> part(byteArrayOf(), "", 403)
            }
        }.build()
        val audio = YouTubeAudio(client) { _, _, _, _ ->
            resolutions++
            YouTubeAudio.parse(id, response(65540))
        }
        assertThrows(IOException::class.java) { audio.open(id, 65536).use { it.read() } }
        assertEquals(2, resolutions)
        audio.open(id).use { assertEquals(3, it.read()) }
    }

    @Test fun timeoutIsNotMaskedByAProfileWithoutAudio() {
        assertThrows(java.net.SocketTimeoutException::class.java) {
            firstPlayable(listOf(1, 2)) {
                if (it == 1) throw java.net.SocketTimeoutException()
                throw YouTubeUnavailable("No format")
            }
        }
    }

    @Test fun previousDownloadIndexRemainsReadable() {
        val saved = DownloadedSong(track.asSong(), "/private/song.cache", 100, 1000)
        val json = kotlinx.serialization.json.Json
        val old = json.encodeToString(DownloadedSong.serializer(), saved)
        assertFalse(old.contains("requestedQuality"))
        assertEquals(saved, json.decodeFromString(DownloadedSong.serializer(), old))
        val updated = saved.copy(requestedQuality = "HIGH", bitrate = 160000)
        assertEquals(updated, json.decodeFromString(DownloadedSong.serializer(),
            json.encodeToString(DownloadedSong.serializer(), updated)))
    }

    @Test fun streamingAndDownloadingReadExactlyTheRequestedBytes() {
        val bytes = ByteArray(2_200_184) { (it % 197).toByte() }
        val format = YouTubeAudio.parse(id, response(bytes.size))
        for (start in listOf(0, 3721, bytes.size - 1)) {
            val source = AudioInput(format, start.toLong(), format.bytes - start) { from, end, _ ->
                assertTrue(end - from < 1024 * 1024)
                part(bytes.copyOfRange(from.toInt(), end.toInt() + 1), "bytes $from-$end/${bytes.size}")
            }
            source.use { assertArrayEquals(bytes.copyOfRange(start, bytes.size), it.readBytes()) }
        }
    }

    @Test fun incompleteAndDeniedTransfersFail() {
        val format = YouTubeAudio.parse(id, response(4096))
        for (value in listOf(part(ByteArray(4), "bytes 0-4095/4096"), part(ByteArray(4096), "bytes 1-4096/4097"),
            part(ByteArray(0), "", 403))) {
            assertThrows(IOException::class.java) {
                AudioInput(format, 0, 4096) { _, _, _ -> value }.use { it.readBytes() }
            }
        }
    }

    @Test fun recoversAtExactByteWithinProviderChunk() {
        val format = YouTubeAudio.parse(id, response(12)).copy(chunkBytes = 5)
        val offsets = mutableListOf<Long>()
        val bytes = ByteArray(12) { it.toByte() }
        val input = AudioInput(format, 0, 12) { first, last, _ ->
            offsets += first
            assertTrue(last - first < 5)
            val end = if (first == 0L) 3 else last.toInt() + 1
            part(bytes.copyOfRange(first.toInt(), end), "bytes $first-$last/12")
        }
        input.use { assertArrayEquals(bytes, it.readBytes()) }
        assertEquals(listOf(0L, 3L, 8L), offsets)
    }

    @Test fun deniedMediaIsNotRetried() {
        val format = YouTubeAudio.parse(id, response(12))
        var attempts = 0
        assertThrows(YouTubeUnavailable::class.java) {
            AudioInput(format, 0, 12) { _, _, _ ->
                attempts++
                part(ByteArray(0), "", 403)
            }.use { it.read() }
        }
        assertEquals(1, attempts)
    }

    @Test fun recoversAcrossFourSeparatedTruncations() {
        val bytes = ByteArray(1048587) { (it % 241).toByte() }
        val format = YouTubeAudio.parse(id, response(bytes.size)).copy(chunkBytes = 524288)
        AudioInput(format, 0, format.bytes) { first, last, _ ->
            val end = minOf(first.toInt() + 262144, last.toInt() + 1)
            part(bytes.copyOfRange(first.toInt(), end), "bytes $first-$last/${bytes.size}")
        }.use { assertArrayEquals(bytes, it.readBytes()) }
    }

    @Test fun interruptedRangeWaitsForNetworkAndContinuesFromCachedIntro() {
        val data = ByteArray(83_000) { (it % 247).toByte() }
        val ranges = mutableListOf<Int>()
        var gates = 0
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            val range = chain.request().header("Range")!!.removePrefix("bytes=")
            val first = range.substringBefore("-").toInt()
            val last = range.substringAfter("-").toInt()
            ranges += first
            if (first > 0) assertEquals(ranges.size - 1, gates)
            if (ranges.size == 3) throw java.net.SocketTimeoutException("lost connection")
            val stop = if (ranges.size == 2) first + 2000 else last + 1
            part(data.copyOfRange(first, stop), "bytes $range/${data.size}")
        }.build()
        val audio = YouTubeAudio(client) { _,_,_,_ -> YouTubeAudio.parse(id, response(data.size)) }
        audio.open(id, beforeRange = { gates++ }).use { assertArrayEquals(data, it.readBytes()) }
        assertEquals(listOf(0, 65536, 67536, 67536), ranges)
        assertEquals(3, gates)
    }
}

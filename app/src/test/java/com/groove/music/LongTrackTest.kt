package com.groove.music

import com.groove.music.playback.ResumeInput
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class LongTrackTest {
    @Test fun twoInterruptionsInThirteenMinuteTrack() {
        val data = ByteArray(31_391_869) { (it % 241).toByte() }
        val positions = listOf(0, 21660389, 23543901, data.size)
        var calls = 0
        ResumeInput(0, -1) { start ->
            check(start == positions[calls].toLong())
            val limit = positions[++calls]
            val bytes = data.copyOfRange(start.toInt(), limit)
            Response.Builder().request(Request.Builder().url("https://example.org").build())
                .code(200).protocol(Protocol.HTTP_1_1).message("OK")
                .header("X-Groove-Range", "bytes $start-${data.lastIndex}/${data.size}")
                .body(object : ResponseBody() {
                    val buf = okio.Buffer().write(bytes)
                    override fun contentType() = "audio/mpeg".toMediaType()
                    override fun source(): okio.BufferedSource = buf
                    override fun contentLength() = data.size - start
                }).build()
        }.use { stream -> assertArrayEquals(data, stream.readBytes()) }
        check(calls == 3)
    }
}

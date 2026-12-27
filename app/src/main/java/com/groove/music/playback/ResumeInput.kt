package com.groove.music.playback

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import okhttp3.Response

/** Keep the extractor alive across a transport failure, including chunked MP3s with no length. */
internal class ResumeInput(
    start: Long,
    requested: Long,
    private val fetch: (Long) -> Response,
) : InputStream() {
    private var position = start
    private var total = -1L
    private var remaining = requested
    private var response: Response? = null
    private var retries = 0
    private var lastFailureAt = start
    private var closed = false
    val length: Long get() = remaining

    init { connect() }

    private fun connect() {
        val next = fetch(position)
        try {
            if (next.code != 200 && next.code != 206) throw IOException("Audio request failed (${next.code})")
            val type = next.body.contentType()?.type
            if (type == "text" || type == "image") throw IOException("Unexpected audio response")
            val span = next.header("X-Groove-Range") ?: next.header("Content-Range")
            val size = next.body.contentLength()
            val full = span == null && next.code == 200
            val actual = if (full) size else {
                val parsed = Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(span.orEmpty())
                    ?: throw IOException("Missing audio range")
                val (first, last, count) = parsed.destructured
                val end = last.toLongOrNull() ?: throw IOException("Invalid range end")
                val bytes = count.toLongOrNull() ?: throw IOException("Invalid audio length")
                if (first.toLongOrNull() != position || end != bytes - 1 || end < position ||
                    (size >= 0 && size != bytes - position)) throw IOException("Wrong audio range")
                bytes
            }
            if (actual >= 0) {
                if (position > actual || (total >= 0 && actual != total)) throw IOException("Audio length changed")
                total = actual
                if (remaining < 0) remaining = total - position
                else remaining = minOf(remaining, total - position)
            }
            // Older deployments can return a chunked 200 starting at zero even for a seek.
            // Discard the prefix instead of feeding it back into the decoder.
            if (full && position > 0) next.body.source().skip(position)
            response = next
        } catch (e: Exception) {
            next.close()
            throw e
        }
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
    }

    override fun read(buffer: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (remaining == 0L) return -1
        while (true) {
            if (closed || Thread.currentThread().isInterrupted) throw InterruptedIOException()
            try {
                if (response == null) connect()
                if (remaining == 0L) return -1
                val max = if (remaining < 0) len else minOf(remaining, len.toLong()).toInt()
                val n = response!!.body.byteStream().read(buffer, off, max)
                if (n < 0) {
                    if (remaining > 0) throw EOFException("Incomplete audio")
                    return -1
                }
                position += n
                if (remaining >= 0) remaining -= n
                return n
            } catch (e: IOException) {
                response?.close()
                response = null
                // Recover again after sustained progress, but bound consecutive stalls.
                if (position - lastFailureAt >= 256 * 1024L) retries = 0
                lastFailureAt = position
                if (closed || Thread.currentThread().isInterrupted || retries++ >= 2) throw e
                if (retries == 2) com.groove.music.data.waitForRangeRetry()
            }
        }
    }

    override fun close() {
        closed = true
        response?.close()
        response = null
    }
}

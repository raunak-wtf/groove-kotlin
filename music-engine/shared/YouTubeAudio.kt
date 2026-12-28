package com.groove.music.data

import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.*
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.metrolist.innertubex.models.YouTubeClient
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal class YouTubeUnavailable(message: String) : IOException(message)
internal class StreamRenewalFailed : IOException("Audio link could not be renewed")

private fun IOException.cancelled() = Thread.currentThread().isInterrupted ||
    (this is InterruptedIOException && this !is java.net.SocketTimeoutException && message != "timeout")

private fun Int.needsRenewal() = this == 401 || this == 403 || this == 404 || this == 410
private val contentRange = Regex("""bytes (\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)

enum class YouTubeQuality { NORMAL, HIGH }

internal data class AudioFormat(
    val url: HttpUrl, val bytes: Long, val itag: Int, val bitrate: Int,
    val title: String, val artist: String, val duration: Double,
    val expires: Long, val mime: String,
    val profile: String = "", val headers: Map<String,String> = emptyMap(),
    val chunkBytes: Long = 1048576L,
) {
    fun sameEncoding(other: AudioFormat) = itag == other.itag && bytes == other.bytes && mime == other.mime

    fun metadata(song: Song) = song.copy(
        title = title.ifBlank { song.title },
        primaryArtist = song.primaryArtist.copy(name = artist.ifBlank { song.primaryArtist.name }),
        durationSec = duration.takeIf { it > 0 } ?: song.durationSec,
    )
}

/** URLs are short-lived, never saved in the library or the playback queue. */
internal class YouTubeAudio(
    private val client: OkHttpClient,
    private val player: (String, YouTubeClient?, Set<String>, YouTubeQuality) -> AudioFormat =
        { id, profile, excluded, quality -> MusicCatalog.player(id, profile, excluded, quality) },
) {
    private val recent = object : LinkedHashMap<String, AudioFormat>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AudioFormat>) = size > 32
    }
    private val intros = object : LinkedHashMap<String, Pair<AudioFormat, ByteArray>>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<AudioFormat, ByteArray>>) = size > 16
    }
    private val locks = Array(16) { Any() }
    private fun key(id: String, quality: YouTubeQuality) = "$id:${quality.name}"

    private fun discard(key: String, failed: AudioFormat) {
        // Another player or the download worker may already have renewed this entry.
        synchronized(recent) { if (recent[key] === failed) recent.remove(key) }
        synchronized(intros) { if (intros[key]?.first === failed) intros.remove(key) }
    }

    // Signed-out catalog profiles. The only usable responses are public, direct audio URLs.
    private val profiles = listOf(null, YouTubeClient.VISIONOS_0_1)
    // A slow encrypted download must not hold up playback on the same HTTP/2 connection.
    private val downloadClient by lazy {
        client.newBuilder().connectionPool(okhttp3.ConnectionPool(1, 1, TimeUnit.MINUTES))
            .dispatcher(okhttp3.Dispatcher()).build()
    }
    private val lookup = client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build()

    private fun resolve(
        id: String,
        stale: AudioFormat? = null,
        quality: YouTubeQuality = YouTubeQuality.HIGH,
    ): AudioFormat {
        if (!Regex("[A-Za-z0-9_-]{11}").matches(id)) throw YouTubeUnavailable("Invalid YouTube video")
        val cacheKey = key(id, quality)
        synchronized(locks[id.hashCode() and 15]) {
            val cached = synchronized(recent) { recent[cacheKey] }
            if (cached != null && cached !== stale && cached.expires > System.currentTimeMillis()) return cached
            val rejected = mutableSetOf<String>()
            val (format, bytes) = firstPlayable(profiles) { profile ->
                val choice = player(id, profile, rejected, quality)
                if (choice.profile.isNotEmpty()) rejected.add(choice.profile)
                if (choice.expires <= System.currentTimeMillis()) throw IOException("Expired audio link")
                if (stale != null && !stale.sameEncoding(choice))
                    throw IOException("Audio format changed")
                val start = AudioInput(choice, 0, minOf(65536L, choice.bytes)) { from, to, audio ->
                    lookup.newCall(mediaRequest(audio, from, to)).execute()
                }.use { it.readBytes() }
                choice to start
            }
            synchronized(intros) { intros[cacheKey] = format to bytes }
            synchronized(recent) { recent[cacheKey] = format }
            return format
        }
    }

    private fun mediaRequest(format: AudioFormat, from: Long, to: Long) =
        Request.Builder().url(format.url).apply { format.headers.forEach { (name,value) -> header(name,value) } }.header("Range", "bytes=$from-$to")
            .header("Accept-Encoding", "identity").build()

    fun prepare(id: String, quality: YouTubeQuality = YouTubeQuality.HIGH): AudioFormat =
        resolve(id, quality = quality)

    fun open(
        id: String,
        start: Long = 0,
        length: Long = -1,
        quality: YouTubeQuality = YouTubeQuality.HIGH,
        beforeRange: () -> Unit = {},
        download: Boolean = false,
    ): AudioInput {
        val format = resolve(id, quality = quality)
        val cacheKey = key(id, quality)
        if (start !in 0..format.bytes) throw IOException("Invalid audio position")
        val count = if (length < 0) format.bytes - start else minOf(length, format.bytes - start)
        val prefix = synchronized(intros) { intros[cacheKey]?.takeIf { it.first === format }?.second }
        var active = format
        return AudioInput(format, start, count, prefix) { position, end, _ ->
            fun refresh() {
                val next = resolve(id, active, quality)
                if (!next.sameEncoding(format)) throw IOException("Audio format changed")
                active = next
            }
            beforeRange()
            if (active.expires <= System.currentTimeMillis()) refresh()
            val transport = if (download) downloadClient else client
            fun fetch() = transport.newCall(mediaRequest(active, position, end)).execute()
            val response = fetch()
            if (response.code.needsRenewal()) {
                response.close()
                discard(cacheKey, active)
                refresh()
                val renewed = fetch()
                if (renewed.code.needsRenewal()) {
                    renewed.close()
                    discard(cacheKey, active)
                    throw StreamRenewalFailed()
                }
                renewed
            } else response
        }
    }

    companion object {
        val shared by lazy {
            YouTubeAudio(OkHttpClient.Builder().followRedirects(false).build())
        }

        internal fun selectAudio(formats: List<AudioFormat>, quality: YouTubeQuality): AudioFormat? =
            when (quality) {
                YouTubeQuality.HIGH -> formats.maxByOrNull { it.bitrate }
                YouTubeQuality.NORMAL -> formats.filter { it.bitrate > 0 }
                    .minByOrNull { kotlin.math.abs(it.bitrate - 128_000) } ?: formats.firstOrNull()
            }

        internal fun parse(
            id: String,
            payload: String,
            quality: YouTubeQuality = YouTubeQuality.HIGH,
        ): AudioFormat {
            try {
                val root = Json.parseToJsonElement(payload).jsonObject
                val status = root["playabilityStatus"]?.jsonObject?.get("status")?.jsonPrimitive?.content
                if (status != "OK") throw YouTubeUnavailable(
                    if (status == "LOGIN_REQUIRED") "YouTube didn’t provide public audio for this track."
                    else "YouTube does not offer this track for audio playback."
                )
                val video = root.getValue("videoDetails").jsonObject
                if (video["videoId"]?.jsonPrimitive?.content != id || video["isLive"]?.jsonPrimitive?.booleanOrNull == true)
                    throw YouTubeUnavailable("This video is unavailable as a music track.")
                val streams = root["streamingData"]?.jsonObject
                val ttl = streams?.get("expiresInSeconds")?.jsonPrimitive?.longOrNull ?: 300
                val expires = System.currentTimeMillis() + (ttl.coerceIn(30, 930) - 30) * 1000
                val formats = (streams?.get("adaptiveFormats") as? JsonArray).orEmpty().mapNotNull { entry ->
                    val f = entry as? JsonObject ?: return@mapNotNull null
                    fun field(name: String) = (f[name] as? JsonPrimitive)?.contentOrNull
                    val mime = field("mimeType")?.substringBefore(';')
                    if (mime !in listOf("audio/mp4", "audio/webm") || "drmFamilies" in f || "drmTrackType" in f) return@mapNotNull null
                    val url = field("url")?.toHttpUrlOrNull() ?: return@mapNotNull null
                    if (!url.isHttps || !url.host.endsWith(".googlevideo.com") || url.port != 443 ||
                        url.username.isNotEmpty() || url.password.isNotEmpty()) return@mapNotNull null
                    val bytes = field("contentLength")?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                    AudioFormat(url, bytes, field("itag")?.toIntOrNull() ?: return@mapNotNull null,
                        field("bitrate")?.toIntOrNull() ?: 0,
                        video["title"]?.jsonPrimitive?.content.orEmpty(),
                        video["author"]?.jsonPrimitive?.content.orEmpty(),
                        video["lengthSeconds"]?.jsonPrimitive?.doubleOrNull ?: 0.0, expires, mime ?: return@mapNotNull null)
                }.toList()
                return selectAudio(formats, quality)
                    ?: throw YouTubeUnavailable("No direct audio available. Try the YouTube video player.")
            } catch (e: RuntimeException) {
                throw IOException("Invalid player response", e)
            }
        }
    }
}

/** Shared by Media3 and the encrypted download worker. Verify every byte range before using it. */
internal class AudioInput(
    val format: AudioFormat,
    start: Long,
    val length: Long,
    private val prefix: ByteArray? = null,
    private val fetch: (Long, Long, AudioFormat) -> Response,
) : InputStream() {
    private var cursor = start
    private val limit = start + length
    private var until = start
    private var response: Response? = null
    private var closed = false
    private var retries = 0
    private var lastFailureAt = start

    private fun nextRange() {
        response?.close()
        response = null
        val end = minOf(cursor + format.chunkBytes, limit) - 1
        val r = fetch(cursor, end, format)
        val full = r.code == 200 && cursor == 0L && r.body.contentLength() == format.bytes
        // A CDN can cap a 206 response below the requested end. Resume exactly
        // after the returned range, without accepting another offset or file.
        val range = if (r.code == 206) contentRange.matchEntire(r.header("Content-Range").orEmpty())?.groupValues else null
        val partialEnd = range?.get(2)?.toLongOrNull()?.takeIf {
            it in cursor..end && range[1].toLongOrNull() == cursor && range[3].toLongOrNull() == format.bytes
        }
        val mime = r.body.contentType()
        if ((!full && partialEnd == null) || (mime?.type != "audio" && mime?.toString() != "application/octet-stream")) {
            r.close()
            if (r.code.needsRenewal()) throw YouTubeUnavailable("Audio link declined")
            if (r.code == 429) throw StreamRenewalFailed()
            throw IOException("Invalid YouTube audio response")
        }
        until = if (partialEnd == null) limit else partialEnd + 1
        response = r
    }

    override fun read(): Int {
        val single = ByteArray(1)
        return if (read(single, 0, 1) < 0) -1 else single[0].toInt() and 255
    }

    override fun read(buffer: ByteArray, off: Int, len: Int): Int {
        if (closed) throw IOException("Audio stream closed")
        if (len == 0) return 0
        if (cursor >= limit) return -1
        if (prefix != null && cursor < prefix.size) {
            val count = minOf(len.toLong(), limit - cursor, prefix.size - cursor).toInt()
            prefix.copyInto(buffer, off, cursor.toInt(), cursor.toInt() + count)
            cursor += count
            until = cursor
            return count
        }
        while (true) {
            if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
            try {
                if (cursor == until) nextRange()
                val n = response!!.body.byteStream().read(buffer, off, minOf(len.toLong(), until - cursor).toInt())
                if (n < 0) throw IOException("Incomplete YouTube audio")
                cursor += n
                return n
            } catch (e: IOException) {
                response?.close()
                response = null
                until = cursor
                // Recover again after sustained progress, but bound consecutive stalls.
                if (cursor - lastFailureAt >= 256 * 1024L) retries = 0
                lastFailureAt = cursor
                if (e is YouTubeUnavailable || e is StreamRenewalFailed || e.cancelled() || closed || retries++ >= 2) throw e
                if (retries == 2) waitForRangeRetry()
            }
        }
    }

    override fun close() {
        closed = true
        response?.close()
        response = null
    }
}

// The first retry is immediate. Space the second one out for brief socket
// failures, and let Media3 interrupt the wait when the user seeks or skips.
internal fun waitForRangeRetry() {
    try {
        Thread.sleep(350L)
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException()
    }
}

internal fun <T, R> firstPlayable(profiles: List<T>, verify: (T) -> R): R {
    var failure: IOException? = null
    for (profile in profiles) {
        if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
        try {
            return verify(profile)
        } catch (e: IOException) {
            if (e.cancelled()) throw e
            // A profile without audio doesn't disprove a network failure on another.
            if (failure == null || failure is YouTubeUnavailable) failure = e
        }
    }
    throw failure ?: YouTubeUnavailable("No playable audio")
}

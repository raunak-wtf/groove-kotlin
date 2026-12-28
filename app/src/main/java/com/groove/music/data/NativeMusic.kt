package com.groove.music.data

import java.io.IOException
import java.io.InterruptedIOException
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

private val punctuation = Regex("[^\\p{L}\\p{N}]+")
private val tag = Regex("(?i)\\s*[\\[(](?:official (?:music )?(?:audio|video)|audio|lyrics?)[\\])]\\s*")
private fun words(s: String) = s.lowercase().replace(punctuation, " ").trim()
private fun artist(s: String) = words(s.substringBefore(" - Topic").substringBefore(" and "))
private fun title(s: String) = words(s.substringBefore('|').replace(tag, " "))

/** Only consider the same recording. Never replace a song with the first text search hit. */
internal fun sameRecording(original: Song, candidate: Song): Boolean {
    if (candidate.id == original.id || original.durationSec <= 0 || candidate.durationSec <= 0 ||
        abs(original.durationSec - candidate.durationSec) > 2) return false
    val name = artist(original.primaryArtist.name)
    if (name.isBlank() || name != artist(candidate.primaryArtist.name)) return false
    fun clean(song: Song) = title(song.title).removePrefix("$name ").removeSuffix(" $name")
    val expected = clean(original)
    if (expected.isBlank() || expected != clean(candidate)) return false
    val versions = Regex("(?i)\\b(remix|slowed|reverb|sped up|cover|karaoke|live|instrumental|lofi|nightcore|acoustic|edit|mashup)\\b")
    return versions.findAll(original.title.lowercase()).map { it.value }.toList() ==
        versions.findAll(candidate.title.lowercase()).map { it.value }.toList()
}

internal class NativeMusic(
    private val audio: YouTubeAudio = YouTubeAudio.shared,
    private val lookup: (Song) -> List<Song> = { song ->
        runBlocking {
            withTimeoutOrNull(4500) {
                YouTubeSource.search("${song.title.substringBefore('|')} ${song.primaryArtist.name}".take(120))
                    .map { it.asSong() }
            } ?: throw java.net.SocketTimeoutException("Recording lookup timed out")
        }
    },
    private val prepare: (String, YouTubeQuality) -> AudioFormat = audio::prepare,
) {
    private val metadata = object : LinkedHashMap<String, Song>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Song>) = size > 512
    }
    private val choices = object : LinkedHashMap<String, String>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > 256
    }
    private val locks = Array(16) { Any() }
    private fun key(id: String, quality: YouTubeQuality) = "$id:${quality.name}"

    fun register(song: Song) {
        val id = song.youtubeId ?: return
        synchronized(metadata) { metadata[id] = song }
    }

    fun resolve(song: Song, quality: YouTubeQuality = YouTubeQuality.NORMAL): Pair<String, AudioFormat> {
        val id = requireNotNull(song.youtubeId)
        register(song)
        val cacheKey = key(id, quality)
        synchronized(locks[id.hashCode() and 15]) {
            val pinned = synchronized(choices) { choices[cacheKey] }
            if (pinned != null) {
                try {
                    return pinned to prepare(pinned, quality)
                } catch (e: YouTubeUnavailable) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                    synchronized(choices) { choices.remove(cacheKey) }
                }
            }
            try {
                return id to prepare(id, quality)
            } catch (e: YouTubeUnavailable) {
                // A connectivity failure needs a retry on this recording, not a search.
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                if (song.durationSec <= 0) throw e
                val candidates = try { lookup(song) } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException()
                } catch (failure: IOException) { throw failure }
                catch (failure: Exception) { throw IOException("Recording lookup failed", failure) }
                for (other in candidates.filter { sameRecording(song, it) }.distinctBy { it.id }.take(2)) {
                    val alternate = other.youtubeId ?: continue
                    if (alternate == pinned) continue
                    try {
                        val verified = prepare(alternate, quality)
                        if (!sameRecording(song, verified.metadata(other))) continue
                        synchronized(choices) { choices[cacheKey] = alternate }
                        return alternate to verified
                    } catch (_: YouTubeUnavailable) {
                        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                    }
                }
                throw YouTubeUnavailable("Audio unavailable for this recording.")
            }
        }
    }

    fun open(
        id: String,
        start: Long = 0,
        length: Long = -1,
        quality: YouTubeQuality = YouTubeQuality.NORMAL,
        beforeRange: () -> Unit = {},
        download: Boolean = false,
        session: RecordingPin? = null,
    ): AudioInput {
        val song = synchronized(metadata) { metadata[id] }
        // Revalidate a previously selected recording on a fresh load. A range reopen
        // must continue from the same recording, even when its signed URL expires.
        val chosen = session?.recording ?: if (start == 0L && song != null) resolve(song, quality).first
            else synchronized(choices) { choices[key(id, quality)] } ?: id
        val input = audio.open(chosen, start, length, quality, beforeRange, download)
        if (session != null && !session.accept(chosen, input.format)) {
            input.close()
            throw IOException("Audio encoding changed during playback")
        }
        return input
    }

    companion object { val shared by lazy { NativeMusic() } }
}

/** One progressive media source can be reopened after a seek, retry, or network change. */
internal class RecordingPin {
    var recording: String? = null
        private set
    private var format: AudioFormat? = null

    fun accept(id: String, next: AudioFormat): Boolean {
        if (recording != null) return recording == id && format?.sameEncoding(next) == true
        recording = id
        format = next
        return true
    }
}

/** Allow one fallback before any bytes are consumed. Never splice encodings on seek. */
internal class StreamingTier(private val preferred: () -> YouTubeQuality) {
    private var pinned: YouTubeQuality? = null

    fun <T> open(offset: Long, load: (YouTubeQuality) -> T): T {
        val tier = pinned ?: preferred()
        try {
            return load(tier).also { pinned = tier }
        } catch (e: YouTubeUnavailable) {
            if (pinned != null || offset != 0L || tier != YouTubeQuality.HIGH ||
                Thread.currentThread().isInterrupted) throw e
            return load(YouTubeQuality.NORMAL).also { pinned = YouTubeQuality.NORMAL }
        }
    }
}

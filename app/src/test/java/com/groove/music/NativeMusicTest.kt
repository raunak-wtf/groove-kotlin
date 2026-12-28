package com.groove.music

import com.groove.music.data.*
import java.io.InterruptedIOException
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class NativeMusicTest {
    private val song = YouTubeTrack("abcdefghijk", "Warning", "Addi Kalyan", "3:00").asSong()
    private val other = YouTubeTrack("zyxwvutsrqp", "WARNING (Official Video) - Addi Kalyan | Haryanvi Songs", "Addi Kalyan and Gem Tunes Haryanvi", "3:00").asSong()
    private val audio = AudioFormat("https://fixture.googlevideo.com/audio".toHttpUrl(), 100, 140,
        128000, "Warning", "Addi Kalyan", 180.0, Long.MAX_VALUE, "audio/mp4")

    @Test fun connectionLossDoesNotLaunchAnAlternateSearchOrSkip() {
        val source = NativeMusic(lookup = { fail("Unexpected search"); emptyList() }) { _, _ ->
            throw java.net.UnknownHostException()
        }
        assertThrows(java.net.UnknownHostException::class.java) { source.resolve(song) }
    }

    @Test fun sessionOnlyAcceptsNewLinksForSameRecordingAndEncoding() {
        val pin = RecordingPin()
        assertTrue(pin.accept("original", audio))
        assertTrue(pin.accept("original", audio.copy(url = "https://fixture.googlevideo.com/fresh".toHttpUrl())))
        assertFalse(pin.accept("alternate", audio))
        assertFalse(pin.accept("original", audio.copy(itag = 251)))
        assertFalse(pin.accept("original", audio.copy(bytes = audio.bytes + 1)))
        assertFalse(pin.accept("original", audio.copy(mime = "audio/webm")))
    }

    @Test fun acceptsOnlyMatchingRecordings() {
        assertTrue(sameRecording(song, other))
        assertFalse(sameRecording(song, song))
        assertFalse(sameRecording(song, other.copy(title = "Warning | Slowed & Reverb")))
        assertFalse(sameRecording(song, other.copy(title = "Warning Remix")))
        assertFalse(sameRecording(song, other.copy(durationSec = 195.0)))
        assertFalse(sameRecording(song, other.copy(primaryArtist = ArtistRef("a","Other artist"))))
        assertFalse(sameRecording(song, other.copy(durationSec = 0.0)))
    }

    @Test fun failedRecordingTriesVerifiedAlternativeAndReusesChoice() {
        val attempts = mutableListOf<String>()
        val source = NativeMusic(lookup = { listOf(song, other.copy(title = "Warning | Live"), other) }) { id, _ ->
            attempts += id
            if (id == song.audioFileId) throw YouTubeUnavailable("Unavailable")
            audio
        }
        repeat(2) { assertEquals(other.audioFileId, source.resolve(song).first) }
        assertEquals(listOf(song.audioFileId, other.audioFileId, other.audioFileId), attempts)
    }

    @Test fun durationFromActualAudioOverridesMisleadingSearchMetadata() {
        val source = NativeMusic(lookup = { listOf(other) }) { id, _ ->
            if (id == song.audioFileId) throw YouTubeUnavailable("Unavailable")
            audio.copy(duration = 192.0)
        }
        assertThrows(YouTubeUnavailable::class.java) { source.resolve(song) }
    }

    @Test fun retryCanRecoverWhenAnAlternateExpires() {
        var restored = false
        val source = NativeMusic(lookup = { listOf(other) }) { id, _ ->
            if ((id == song.audioFileId) != restored) throw YouTubeUnavailable("Unavailable")
            audio
        }
        assertEquals(other.audioFileId, source.resolve(song).first)
        restored = true
        assertEquals(song.audioFileId, source.resolve(song).first)
    }

    @Test fun normalAndHighResolveSeparately() {
        val seen = mutableListOf<Pair<String, YouTubeQuality>>()
        val source = NativeMusic(lookup = { emptyList() }) { id, quality ->
            seen += id to quality
            audio.copy(bitrate = if (quality == YouTubeQuality.HIGH) 256_000 else 128_000)
        }
        assertEquals(128_000, source.resolve(song, YouTubeQuality.NORMAL).second.bitrate)
        assertEquals(256_000, source.resolve(song, YouTubeQuality.HIGH).second.bitrate)
        assertTrue(seen.contains(song.audioFileId to YouTubeQuality.NORMAL))
        assertTrue(seen.contains(song.audioFileId to YouTubeQuality.HIGH))
    }

    @Test fun directPlaybackAndCancellationNeverSearchAgain() {
        val direct = NativeMusic(lookup = { error("unexpected lookup") }) { _, _ -> audio }
        assertEquals(song.audioFileId, direct.resolve(song).first)
        val cancelled = NativeMusic(lookup = { error("unexpected lookup") }) { _, _ -> throw InterruptedIOException() }
        assertThrows(InterruptedIOException::class.java) { cancelled.resolve(song) }
    }

    @Test fun streamFallsBackOnceAndPinsChoiceForSeeks() {
        val stream = StreamingTier { YouTubeQuality.HIGH }
        val seen = mutableListOf<YouTubeQuality>()
        for (offset in listOf(0L, 16000L, 0L)) {
            assertEquals(140, stream.open(offset) {
                seen += it
                if (it == YouTubeQuality.HIGH) throw YouTubeUnavailable("No high format")
                140
            })
        }
        assertEquals(listOf(YouTubeQuality.HIGH, YouTubeQuality.NORMAL, YouTubeQuality.NORMAL, YouTubeQuality.NORMAL), seen)
    }

    @Test fun playbackNeverSwitchesFormatsInsideAStream() {
        val stream = StreamingTier { YouTubeQuality.HIGH }
        stream.open(0) { it }
        var requests = 0
        assertThrows(YouTubeUnavailable::class.java) {
            stream.open<Unit>(100) { requests++; throw YouTubeUnavailable("Expired") }
        }
        assertEquals(1, requests)
    }

    @Test fun cancellationAndNetworkErrorsDoNotTriggerQualitySwitches() {
        val stream = StreamingTier { YouTubeQuality.HIGH }
        var requests = 0
        assertThrows(InterruptedIOException::class.java) {
            stream.open<Unit>(0) { requests++; throw InterruptedIOException() }
        }
        assertEquals(1, requests)
    }
}

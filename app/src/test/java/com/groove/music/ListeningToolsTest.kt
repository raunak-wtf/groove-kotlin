package com.groove.music

import com.groove.music.data.ArtistRef
import com.groove.music.data.Song
import com.groove.music.data.MusicCatalog
import com.groove.music.data.YouTubeTrack
import com.groove.music.playback.*
import org.junit.Assert.*
import org.junit.Test

class ListeningToolsTest {
    private val seed = Song("a", "Night", audioFileId = "file", primaryArtist = ArtistRef("1", "Mira"), genre = "Soul")
    private val other = seed.copy(id = "b", title = "Dawn", primaryArtist = ArtistRef("2", "Ash"), genre = "Pop")

    @Test fun countdownRoundsUpAndStopsAtDeadline() {
        val timer = SleepTimer.Deadline(60_000)
        assertEquals(60L, timer.remainingSeconds(0))
        assertEquals(1L, timer.remainingSeconds(59_999))
        assertEquals(0L, timer.remainingSeconds(60_000))
        assertEquals(0L, timer.remainingSeconds(66_000))
    }

    @Test fun seeksStayInsideTrack() {
        assertEquals(0L, seekTarget(3000, 60000, -10))
        assertEquals(60000L, seekTarget(55000, 60000, 10))
        assertEquals(25000L, seekTarget(15000, 60000, 10))
    }

    @Test fun searchPreservesOriginalPositionsAndDuplicates() {
        val queue = listOf(seed, other, seed)
        assertEquals(listOf(0, 2), queueIndices(queue, " miRA "))
        assertEquals(listOf(1), queueIndices(queue, "DAWN"))
        assertEquals(listOf(0, 1, 2), queueIndices(queue, ""))
        assertTrue(queueIndices(queue, "none").isEmpty())
    }

    @Test fun radioSkipsQueuedSongsAndDuplicateRecordings() {
        val picks = listOf(seed, seed.copy(id = "yt:one", title = " night "), other, other)
        assertEquals(listOf(other), radioPicks(seed, listOf(seed), picks, false))
    }

    @Test fun offlineRadioPrioritizesArtistThenGenreAndLimitsResults() {
        val genre = other.copy(id = "c", title = "Same genre", genre = seed.genre)
        val artist = seed.copy(id = "d", title = "Same artist")
        val candidates = (1..20).map { other.copy(id = "track$it", title = "Song $it") } + genre + artist
        val result = radioPicks(seed, listOf(seed), candidates, true)
        assertEquals(listOf(artist, genre), result.take(2))
        assertEquals(10, result.size)
        assertEquals(candidates.take(10), radioPicks(seed, listOf(seed), candidates, false))
    }

    @Test fun radioFiltersCompilationsAndSeed() {
        val single = YouTubeTrack("abc", "Night", "Mira")
        val tracks = listOf(single, single, single.copy(id = "seed"),
            single.copy(id = "def", title = "BEST OF Mira"),
            single.copy(id = "ghi", title = "Top 10 songs"))
        assertEquals(listOf(single), MusicCatalog.radioSingles("seed", tracks))
    }

    @Test fun artistSearchCollapsesVideoVariantsButKeepsLiveVersions() {
        val single = YouTubeTrack("a", "Mira X Ash - Night (Official Video) | Studio", "Studio")
        val lyric = YouTubeTrack("b", "Mira - Night (Official Lyrical Video)", "Mira")
        val live = YouTubeTrack("c", "Mira - Night (Live)", "Mira")
        val mix = YouTubeTrack("d", "Mira songs", "Mix", "1:20:00")
        assertEquals(listOf(single, live), MusicCatalog.artistPicks("seed", "Mira", listOf(single, lyric, live, mix)))
    }
}

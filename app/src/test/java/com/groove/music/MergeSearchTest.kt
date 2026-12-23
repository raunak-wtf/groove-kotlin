package com.groove.music

import com.groove.music.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class MergeSearchTest {
    @Test fun lookupTriesNextSourceOnlyAfterFailure() {
        val calls = mutableListOf<String>()
        val result = firstPlayable(listOf("first","second","third")) {
            calls.add(it)
            if (it == "first") throw IOException("unavailable")
            "audio"
        }
        assertEquals("audio", result)
        assertEquals(listOf("first","second"), calls)
        assertThrows(IOException::class.java) { firstPlayable(listOf("blocked")) { throw IOException() } }
    }

    @Test fun oneListKeepsCatalogPriorityAndAcceptsEitherSourceAlone() {
        val tracks = (1..4).map { Song(id = "local$it", title = "Song $it", audioFileId = "audio$it",
            primaryArtist = ArtistRef("artist", "Band")) }
        val video = YouTubeTrack("abcdefghijk", "New song", "Band").asSong()
        val duplicate = YouTubeTrack("zzzzzzzzzzz", " song 1 ", "BAND").asSong()
        assertEquals(tracks, mergeSearch(tracks, emptyList()))
        assertEquals(listOf(video), mergeSearch(emptyList(), listOf(video)))
        assertEquals(tracks.take(3) + video + tracks.last(), mergeSearch(tracks, listOf(video, duplicate)))
    }
}

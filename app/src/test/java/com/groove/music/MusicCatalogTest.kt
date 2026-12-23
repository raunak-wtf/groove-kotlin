package com.groove.music

import com.groove.music.data.MusicCatalog
import com.metrolist.innertubex.pages.ArtistRef
import com.metrolist.innertubex.pages.SongItem
import org.junit.Assert.*
import org.junit.Test

class MusicCatalogTest {
    @Test fun musicItemsKeepTrackIdentityArtistsAndDuration() {
        val song = SongItem("abcdefghijk", "Song", null, listOf(ArtistRef("A", null), ArtistRef("B", null)), durationSeconds = 784)
        val results = MusicCatalog.tracks(listOf(song, song, song.copy(id = "bad"), song.copy(title = "", id = "abcdefghij2")))
        val track = results.single()
        assertEquals("A, B", track.channel)
        assertEquals("13:04", track.duration)
        assertEquals("yt:abcdefghijk", track.asSong().id)
        assertEquals(784000L, track.asSong().durationMs)
    }
}

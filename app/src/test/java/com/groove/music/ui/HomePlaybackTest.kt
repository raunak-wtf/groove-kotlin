package com.groove.music.ui

import com.groove.music.data.ArtistRef
import com.groove.music.data.Song
import com.groove.music.playback.PlayerUiState
import com.groove.music.ui.screens.HomePlayback
import com.groove.music.ui.screens.homePlayback
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class HomePlaybackTest {
    private val song = Song("one", "Song", audioFileId = "track", primaryArtist = ArtistRef("a", "Artist"))

    @Test fun homeOnlyUpdatesWhenPlaybackControlsChange() = runBlocking {
        val playing = PlayerUiState(current = song, isPlaying = true)
        val events = buildList {
            add(PlayerUiState())
            add(playing)
            repeat(100) { add(playing.copy(positionMs = it * 300L)) }
            add(playing.copy(current = song.copy(liked = true), durationMs = 100_000))
            add(playing.copy(isPlaying = false))
            add(playing.copy(current = song.copy(id = "two")))
            add(PlayerUiState())
        }
        assertEquals(
            listOf(
                HomePlayback(null, false),
                HomePlayback("one", true),
                HomePlayback("one", false),
                HomePlayback("two", true),
                HomePlayback(null, false),
            ),
            events.asFlow().map { it.homePlayback() }.distinctUntilChanged().toList(),
        )
    }
}

package com.groove.music

import com.groove.music.data.ArtistRef
import com.groove.music.data.JamQueueItem
import com.groove.music.data.JamState
import com.groove.music.data.Song
import com.groove.music.playback.JamSync
import com.groove.music.playback.JamSyncAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JamSyncTest {
    private fun song(id: String) = Song(
        id = id, title = "Track $id", audioFileId = "audio-$id",
        durationSec = 200.0, primaryArtist = ArtistRef("a1", "Artist"),
    )

    private fun jam(
        current: Song?,
        playing: Boolean = true,
        positionNow: Double = 10.0,
        queue: List<JamQueueItem> = emptyList(),
    ) = JamState(
        id = "j1", name = "Jam", hostId = "host", isPlaying = playing,
        positionSec = positionNow, positionNow = positionNow,
        currentSong = current, queue = queue,
    )

    @Test fun pausesWhenHostHasNoSong() {
        assertTrue(JamSync.decide("s1", true, 5000, jam(null)) is JamSyncAction.Pause)
    }

    @Test fun loadsDifferentTrackAtServerPosition() {
        val action = JamSync.decide("s1", false, 0, jam(song("s2")))
        assertTrue(action is JamSyncAction.Load)
        action as JamSyncAction.Load
        assertEquals("s2", action.song.id)
        assertEquals(10000L, action.positionMs)
        assertTrue(action.play)
    }

    @Test fun loadsPausedTrackWithoutPlaying() {
        val action = JamSync.decide(null, false, 0, jam(song("s2"), playing = false))
        assertTrue(action is JamSyncAction.Load)
        assertEquals(false, (action as JamSyncAction.Load).play)
    }

    @Test fun correctsDriftBeyondTwoSeconds() {
        val action = JamSync.decide("s1", true, 6500, jam(song("s1"), positionNow = 10.0))
        assertTrue(action is JamSyncAction.Seek)
        assertEquals(10000L, (action as JamSyncAction.Seek).positionMs)
    }

    @Test fun toleratesSmallDrift() {
        val action = JamSync.decide("s1", true, 9500, jam(song("s1"), positionNow = 10.0))
        assertTrue(action is JamSyncAction.Nothing)
    }

    @Test fun resumesWhenHostPlays() {
        val action = JamSync.decide("s1", false, 10000, jam(song("s1"), playing = true))
        assertTrue(action is JamSyncAction.Play)
    }

    @Test fun pausesWhenHostPauses() {
        val action = JamSync.decide("s1", true, 10000, jam(song("s1"), playing = false))
        assertTrue(action is JamSyncAction.Pause)
    }

    @Test fun negativePositionsClampToZero() {
        val action = JamSync.decide(null, false, 0, jam(song("s2"), positionNow = -3.0))
        assertEquals(0L, (action as JamSyncAction.Load).positionMs)
    }

    @Test fun hostQueueAdditionsSkipKnownSongs() {
        val state = jam(
            song("s1"),
            queue = listOf(
                JamQueueItem(id = "q1", song = song("s1")),
                JamQueueItem(id = "q2", song = song("s2")),
                JamQueueItem(id = "q3", song = song("s3")),
            ),
        )
        val additions = JamSync.hostQueueAdditions(setOf("s1", "s3"), state)
        assertEquals(listOf("s2"), additions.map { it.id })
    }
}

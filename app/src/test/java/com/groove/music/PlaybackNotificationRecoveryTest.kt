package com.groove.music

import androidx.media3.common.Player
import com.groove.music.playback.restorePlaybackCard
import com.groove.music.playback.wantsPlaybackCard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PlaybackNotificationRecoveryTest {
    @Test fun pausedDismissalStaysDismissedUntilPlay() = runBlocking {
        var posts = 0
        suspend fun event(play: Boolean, state: Int) = restorePlaybackCard(
            active = { wantsPlaybackCard(true, play, state) },
            missing = { false }, refresh = { posts++ }, wait = {},
        )
        event(false, Player.STATE_READY)
        event(false, Player.STATE_IDLE)
        assertEquals(0, posts)
        event(true, Player.STATE_BUFFERING)
        assertEquals(1, posts)
        event(true, Player.STATE_READY)
        assertEquals(2, posts)
        assertFalse(wantsPlaybackCard(false, true, Player.STATE_READY))
        assertFalse(wantsPlaybackCard(true, true, Player.STATE_ENDED))
    }

    @Test fun retriesUntilVisibleThenStops() = runBlocking {
        var posts = 0
        val waits = mutableListOf<Long>()
        restorePlaybackCard({ true }, { posts < 2 }, { posts++ }, { waits.add(it) })
        assertEquals(2, posts)
        assertEquals(listOf(350L, 900L), waits)
    }

    @Test fun stopsIfPausedDuringSystemCheck() = runBlocking {
        var active = true
        var posts = 0
        restorePlaybackCard({ active }, { active = false; true }, { posts++ }, {})
        assertEquals(1, posts)
    }

    @Test fun recoveryNeverPollsIndefinitely() = runBlocking {
        var posts = 0
        restorePlaybackCard({ true }, { true }, { posts++ }, {})
        assertEquals(4, posts)
    }
}

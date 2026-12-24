package com.groove.music.playback

import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield

internal fun wantsPlaybackCard(hasTrack: Boolean, playWhenReady: Boolean, state: Int): Boolean =
    hasTrack && playWhenReady && (state == Player.STATE_BUFFERING || state == Player.STATE_READY)

// Repost once even when Android still lists the old card as active. Subsequent
// attempts are bounded and stop as soon as the system confirms the post.
internal suspend fun restorePlaybackCard(
    active: () -> Boolean,
    missing: suspend () -> Boolean,
    refresh: () -> Unit,
    wait: suspend (Long) -> Unit = { delay(it) },
) {
    yield() // let Media3's notification controller consume the player events first
    if (!active()) return
    refresh()
    for (interval in listOf(350L, 900L, 2000L)) {
        wait(interval)
        if (!active() || !missing() || !active()) return
        refresh()
    }
}

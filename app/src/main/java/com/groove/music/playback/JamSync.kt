package com.groove.music.playback

import com.groove.music.data.JamState
import com.groove.music.data.Song
import kotlin.math.abs

/** Which jam the local player is currently bound to. */
data class JamSession(
    val id: String,
    val name: String,
    val isHost: Boolean,
)

/** What the local player should do for one polled jam state. */
sealed interface JamSyncAction {
    data object Nothing : JamSyncAction
    data object Pause : JamSyncAction
    data object Play : JamSyncAction
    data class Load(val song: Song, val positionMs: Long, val play: Boolean) : JamSyncAction
    data class Seek(val positionMs: Long) : JamSyncAction
}

/**
 * Pure jam sync decisions, mirroring the web player's syncJamState:
 * participants follow the host with >2s drift correction, the host only
 * mirrors new shared-queue additions into the local queue.
 */
object JamSync {
    const val DRIFT_MS = 2000L

    fun decide(localId: String?, localPlaying: Boolean, localPositionMs: Long, state: JamState): JamSyncAction {
        val song = state.currentSong ?: return JamSyncAction.Pause
        val targetMs = (state.positionNow * 1000).toLong().coerceAtLeast(0L)
        if (localId != song.id) return JamSyncAction.Load(song, targetMs, state.isPlaying)
        return when {
            abs(localPositionMs - targetMs) > DRIFT_MS -> JamSyncAction.Seek(targetMs)
            state.isPlaying && !localPlaying -> JamSyncAction.Play
            !state.isPlaying && localPlaying -> JamSyncAction.Pause
            else -> JamSyncAction.Nothing
        }
    }

    /** Songs added to the shared jam playlist that the host's local queue is missing. */
    fun hostQueueAdditions(localIds: Set<String>, state: JamState): List<Song> =
        state.queue.map { it.song }.filter { it.id !in localIds }
}

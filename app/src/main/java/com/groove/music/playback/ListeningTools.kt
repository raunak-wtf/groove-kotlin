package com.groove.music.playback

import com.groove.music.data.Song

internal sealed interface SleepTimer {
    data object Off : SleepTimer
    data object TrackEnd : SleepTimer
    data class Deadline(val atMs: Long) : SleepTimer {
        fun remainingSeconds(nowMs: Long) = ((atMs - nowMs).coerceAtLeast(0) + 999) / 1000
    }
}

internal fun seekTarget(positionMs: Long, durationMs: Long, seconds: Int): Long =
    (positionMs + seconds * 1000L).coerceIn(0L, durationMs.coerceAtLeast(0))

internal fun queueIndices(queue: List<Song>, query: String): List<Int> {
    val term = query.trim()
    return queue.indices.filter { index ->
        val song = queue[index]
        term.isEmpty() || song.title.contains(term, true) || song.primaryArtist.name.contains(term, true)
    }
}

internal fun radioPicks(seed: Song, queue: List<Song>, candidates: List<Song>, local: Boolean): List<Song> {
    fun Song.key() = title.trim().lowercase() to primaryArtist.name.trim().lowercase()
    val ids = queue.mapTo(hashSetOf()) { it.id }
    val names = queue.mapTo(hashSetOf()) { it.key() }
    val fresh = candidates.filter { ids.add(it.id) && names.add(it.key()) }
    return (if (!local) fresh else fresh.sortedByDescending {
        var score = if (it.primaryArtist.name.equals(seed.primaryArtist.name, true)) 4 else 0
        if (seed.genre.isNotBlank() && !seed.genre.equals("YouTube", true) &&
            seed.genre.equals(it.genre, true)) score += 2
        if (it.liked) score++
        score
    }).take(10)
}

package com.groove.music.data

/** Session-memory cache for fetched lyrics, keyed by song id. */
object LyricsCache {
    private val map = mutableMapOf<String, LyricsResponse>()
    fun get(songId: String): LyricsResponse? = map[songId]
    fun put(songId: String, value: LyricsResponse) {
        if (map.size > 120) map.clear()
        map[songId] = value
    }
}

package com.groove.music.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class RecentQuery(val query: String, val at: Long)

@Serializable
data class RecentSong(val song: Song, val at: Long)

/** Add a query, newest first. Skips links and too-short terms; dedups case-insensitively. */
internal fun insertRecentQuery(
    list: List<RecentQuery>,
    query: String,
    at: Long,
    max: Int = 10,
): List<RecentQuery> {
    val clean = query.trim().take(60)
    if (clean.length < 2 || clean.contains("://")) return list
    return (list.filterNot { it.query.equals(clean, true) } + RecentQuery(clean, at))
        .sortedByDescending { it.at }
        .take(max)
}

/** Add a searched song, newest first, deduplicated by id. */
internal fun insertRecentSong(
    list: List<RecentSong>,
    song: Song,
    at: Long,
    max: Int = 20,
): List<RecentSong> =
    (list.filterNot { it.song.id == song.id } + RecentSong(song, at))
        .sortedByDescending { it.at }
        .take(max)

/**
 * Recent search history — the queries the user engaged from and the songs they
 * played, downloaded or queued straight from search results. Everything the
 * TasteMaker learns from lives here.
 */
class RecentSearchStore(context: Context, private val json: Json, suffix: String) {
    private val prefs = context.getSharedPreferences("recent_search$suffix", Context.MODE_PRIVATE)

    private val _queries = MutableStateFlow(loadQueries())
    val queries: StateFlow<List<RecentQuery>> = _queries

    private val _songs = MutableStateFlow(loadSongs())
    val songs: StateFlow<List<RecentSong>> = _songs

    fun recordQuery(query: String) {
        val updated = insertRecentQuery(_queries.value, query, System.currentTimeMillis())
        if (updated == _queries.value) return
        prefs.edit().putString(KEY_QUERIES, json.encodeToString(ListSerializer(RecentQuery.serializer()), updated)).apply()
        _queries.value = updated
    }

    fun recordSong(song: Song) {
        val updated = insertRecentSong(_songs.value, song, System.currentTimeMillis())
        if (updated == _songs.value) return
        prefs.edit().putString(KEY_SONGS, json.encodeToString(ListSerializer(RecentSong.serializer()), updated)).apply()
        _songs.value = updated
    }

    fun removeQuery(query: String) {
        val updated = _queries.value.filterNot { it.query.equals(query.trim(), true) }
        if (updated == _queries.value) return
        prefs.edit().putString(KEY_QUERIES, json.encodeToString(ListSerializer(RecentQuery.serializer()), updated)).apply()
        _queries.value = updated
    }

    fun clear() {
        prefs.edit().remove(KEY_QUERIES).remove(KEY_SONGS).apply()
        _queries.value = emptyList()
        _songs.value = emptyList()
    }

    private fun loadQueries(): List<RecentQuery> =
        prefs.getString(KEY_QUERIES, null)?.let {
            runCatching { json.decodeFromString(ListSerializer(RecentQuery.serializer()), it) }
                .getOrDefault(emptyList())
        } ?: emptyList()

    private fun loadSongs(): List<RecentSong> =
        prefs.getString(KEY_SONGS, null)?.let {
            runCatching { json.decodeFromString(ListSerializer(RecentSong.serializer()), it) }
                .getOrDefault(emptyList())
        } ?: emptyList()

    companion object {
        private const val KEY_QUERIES = "queries"
        private const val KEY_SONGS = "songs"
    }
}

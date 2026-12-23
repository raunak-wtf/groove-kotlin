package com.groove.music.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal fun List<Song>.availableIn(files: Map<String, DownloadedSong>) = mapNotNull { song ->
    files[song.id]?.song?.takeIf { it.audioFileId == song.audioFileId }
}

internal fun List<Song>.matching(query: String): List<Song> {
    val q = query.trim()
    return if (q.isEmpty()) this else filter { song ->
        song.title.contains(q, true) || song.primaryArtist.name.contains(q, true) ||
            song.artists.any { it.name.contains(q, true) }
    }
}

internal data class Shelf(val key: String, val title: String, val songs: List<Song>)

internal suspend fun SessionStore.localShelves(
    files: Map<String, DownloadedSong>, json: Json,
): List<Shelf> = withContext(Dispatchers.IO) {
    val owner = token() ?: return@withContext emptyList()
    fun read(path: String) = shelves.read(path, owner)
    val likes = json.cached<SharedCollection>(read("/api/mobile?view=likes"))?.songs
        ?: json.cached<LibraryResponse>(read("/api/library"))?.likedSongs
        ?: files.values.map { it.song }.filter { it.liked }
    val lists = json.cached<PlaylistsResponse>(read("/api/playlists"))?.playlists.orEmpty()
    val result = buildList {
        add(Shelf("likes", "Favourites", likes.availableIn(files)))
        for (list in lists) {
            val songs = json.cached<SharedCollection>(read("/api/mobile?view=playlist&playlist=" + list.id))?.songs
                ?: json.cached<PlaylistResponse>(read("/api/playlists/" + list.id))?.playlist?.songs.orEmpty()
            val playable = songs.availableIn(files)
            if (playable.isNotEmpty()) add(Shelf("list-" + list.id, list.name, playable))
        }
    }
    if (token() == owner) result else emptyList()
}

private inline fun <reified T> Json.cached(raw: String?): T? =
    raw?.let { runCatching { decodeFromString<T>(it) }.getOrNull() }


internal data class LocalQueue(val songs: List<Song>, val index: Int, val removed: List<Int>)

internal fun localQueue(queue: List<Song>, current: Int, files: Map<String, DownloadedSong>): LocalQueue? {
    val removed = queue.indices.filter { files[queue[it].id]?.song?.audioFileId != queue[it].audioFileId }
    if (current !in queue.indices || current in removed) return null
    return LocalQueue(queue.availableIn(files), current - removed.count { it < current }, removed)
}

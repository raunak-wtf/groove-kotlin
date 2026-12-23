package com.groove.music.data

/** Keep the first catalog matches, then interleave sources without duplicating the same recording. */
internal fun mergeSearch(catalog: List<Song>, videos: List<Song>): List<Song> {
    fun fingerprint(song: Song) = song.title.trim().lowercase() to song.primaryArtist.name.trim().lowercase()
    val known = catalog.mapTo(mutableSetOf(), ::fingerprint)
    val extra = videos.filterNot { fingerprint(it) in known }
    return buildList {
        addAll(catalog.take(3))
        for (i in 0 until maxOf(catalog.size - 3, extra.size)) {
            extra.getOrNull(i)?.let { add(it) }
            catalog.getOrNull(i + 3)?.let { add(it) }
        }
    }.distinctBy { it.id }
}

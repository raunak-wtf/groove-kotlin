package com.groove.music.data

import com.metrolist.innertubex.pages.SongItem
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal fun SongItem.toGrooveSong(): Song? {
    if (!Regex("[A-Za-z0-9_-]{11}").matches(id) || title.isBlank()) return null
    if (musicVideoType?.contains("PODCAST", ignoreCase = true) == true) return null
    val names = artists.mapNotNull { it.name?.takeIf { name -> name.isNotBlank() } }
    val artistName = names.joinToString(", ").ifBlank { "YouTube" }
    val seconds = durationSeconds?.takeIf { it > 0 } ?: 0
    val cover = thumbnail?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    return Song(
        id = "yt:$id",
        title = title.trim(),
        audioFileId = id,
        coverFileId = cover,
        durationSec = seconds.toDouble(),
        genre = "YouTube",
        primaryArtist = ArtistRef(
            id = artists.firstOrNull()?.id?.takeIf { it.isNotBlank() } ?: "yt:$id",
            name = artistName,
        ),
        artists = artists.map {
            SongArtist(
                id = it.id.orEmpty().ifBlank { "yt:$id" },
                name = it.name.orEmpty().ifBlank { artistName },
            )
        },
    )
}

internal object YouTubeHome {
    private val validId = Regex("[A-Za-z0-9_-]{11}")

    internal data class CuratedSection(val title: String, val query: String)

    internal val curatedSections = listOf(
        CuratedSection("Trending on YouTube", "trending music hits"),
        CuratedSection("Bollywood & Punjabi", "bollywood punjabi hits songs"),
        CuratedSection("Chill & lo-fi", "chill lofi songs"),
        CuratedSection("Party & energy", "upbeat party songs"),
        CuratedSection("Love songs", "romantic love songs"),
    )

    private fun YouTubeTrack.asHomeSong(): Song? {
        if (!validId.matches(id) || title.isBlank()) return null
        return asSong().let { song ->
            val cleanArtist = channel.trim().ifBlank { "YouTube" }
            song.copy(
                title = song.title.trim(),
                primaryArtist = song.primaryArtist.copy(name = cleanArtist),
                artists = listOf(SongArtist(id = "yt:$id", name = cleanArtist)),
            )
        }
    }

    private suspend fun searchSection(query: String): List<Song> =
        optionalFeed {
            withTimeoutOrNull(5000) { YouTubeSource.searchPublic(query, shortOnly = true) }.orEmpty()
                .mapNotNull { it.asHomeSong() }
                .filter { it.durationSec <= 0.0 || it.durationSec in 20.0..1800.0 }
                .distinctBy { it.id }
                .take(14)
        }.orEmpty()

    internal fun buildFeed(
        sections: List<Pair<String, List<Song>>>,
        chips: List<YouTubeChip> = emptyList(),
    ): YouTubeHomeFeed {
        val cleaned = sections.mapNotNull { (title, songs) ->
            val unique = songs.distinctBy { it.id }.take(18)
            if (unique.isEmpty()) null else YouTubeHomeSection(title, unique)
        }.distinctBy { it.title.lowercase() }
        val quick = roundRobin(cleaned.map { it.songs }).distinctBy { it.id }.take(16)
        val trending = cleaned.firstOrNull { it.title.contains("trending", ignoreCase = true) }?.songs
            ?: cleaned.firstOrNull()?.songs.orEmpty()
        val artists = cleaned.flatMap { section ->
            section.songs.map { song ->
                HomeArtist(
                    id = song.primaryArtist.id,
                    name = song.primaryArtist.name,
                    thumbnail = song.coverFileId,
                    subtitle = "YouTube",
                )
            }
        }.distinctBy { it.name }.take(12)
        val feedChips = chips.ifEmpty {
            curatedSections.map { YouTubeChip(it.title, it.query) }
        }
        return YouTubeHomeFeed(
            sections = cleaned,
            quickPicks = quick,
            artists = artists,
            chips = feedChips,
            charts = trending.distinctBy { it.id }.take(24),
        )
    }

    suspend fun fetch(
        chipParams: String? = null,
        onProgress: (YouTubeHomeFeed) -> Unit = {},
    ): YouTubeHomeFeed {
        val queries = if (chipParams.isNullOrBlank()) {
            curatedSections
        } else {
            listOf(CuratedSection("YouTube picks", chipParams))
        }
        val slots = Semaphore(2)
        val updates = Mutex()
        val collected = sortedMapOf<Int, List<Song>>()
        var latest = YouTubeHomeFeed()
        coroutineScope {
            queries.forEachIndexed { index, section ->
                launch {
                    val songs = slots.withPermit { searchSection(section.query) }
                    if (songs.isNotEmpty()) updates.withLock {
                        // Show the first ready shelf and retain editorial order as others arrive.
                        collected[index] = songs
                        latest = buildFeed(collected.map { queries[it.key].title to it.value })
                        onProgress(latest)
                    }
                }
            }
        }
        return latest
    }

    suspend fun fetchChip(query: String?): YouTubeHomeFeed? {
        if (query.isNullOrBlank()) return null
        val songs = searchSection(query)
        if (songs.isEmpty()) return null
        return buildFeed(listOf("YouTube picks" to songs))
    }

    fun mixes(groove: HomeFeed, youtube: YouTubeHomeFeed): List<HomeMix> =
        buildMixes(
            groove,
            youtube,
            mapOf(
                "chill" to sectionSongs(youtube, "chill"),
                "energy" to sectionSongs(youtube, "party"),
                "focus" to sectionSongs(youtube, "focus"),
                "romance" to sectionSongs(youtube, "love"),
                "discover" to sectionSongs(youtube, "fresh"),
            ),
        )

    private fun sectionSongs(youtube: YouTubeHomeFeed, keyword: String): List<Song> =
        youtube.sections.firstOrNull { it.title.contains(keyword, ignoreCase = true) }?.songs.orEmpty()

    internal fun buildMixes(
        groove: HomeFeed,
        youtube: YouTubeHomeFeed,
        searches: Map<String, List<Song>>,
    ): List<HomeMix> {
        val ytPool = (youtube.quickPicks + youtube.sections.flatMap { it.songs } + youtube.charts)
            .distinctBy { it.id }
        val groovePool = (groove.forYou + groove.trending + groove.discover + groove.onRepeat + groove.recentPlays)
            .distinctBy { it.id }
        val fallbackPool = ytPool.ifEmpty { groovePool }
        val result = mutableListOf<HomeMix>()

        fun addMix(id: String, title: String, subtitle: String, songs: List<Song>, shift: Int) {
            val clean = songs.distinctBy { it.id }.take(20)
            val filled = if (clean.size >= 4) clean else {
                (clean + rotated(fallbackPool, shift)).distinctBy { it.id }.take(20)
            }
            if (filled.isNotEmpty()) result += HomeMix(id, title, subtitle, filled)
        }

        addMix("daily", "Daily Mix", "Groove + YouTube picks", interleave(groovePool, youtube.quickPicks.ifEmpty { ytPool }), 0)
        addMix("discover", "Discover Mix", "Fresh finds from YouTube", interleave(groove.discover + youtube.charts + ytPool.drop(8), searches["discover"].orEmpty()), 1)
        addMix("chill", "Chill Mix", "Laid-back picks", interleave(rotated(groovePool, 2), searches["chill"].orEmpty()), 2)
        addMix("energy", "Energy Mix", "Upbeat tracks to move", interleave(rotated(groovePool, 3), searches["energy"].orEmpty()), 3)
        addMix("focus", "Focus Mix", "Instrumental flow", interleave(rotated(groovePool, 4), searches["focus"].orEmpty()), 4)
        addMix("romance", "Romance Mix", "Soft songs for slow hours", interleave(rotated(groovePool, 5), searches["romance"].orEmpty()), 5)
        return result
    }

    private fun roundRobin(lists: List<List<Song>>): List<Song> {
        val result = mutableListOf<Song>()
        val max = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) {
            for (list in lists) list.getOrNull(i)?.let(result::add)
        }
        return result
    }

    private fun interleave(first: List<Song>, second: List<Song>): List<Song> {
        val result = ArrayList<Song>(first.size + second.size)
        val count = maxOf(first.size, second.size)
        for (i in 0 until count) {
            first.getOrNull(i)?.let(result::add)
            second.getOrNull(i)?.let(result::add)
        }
        return result
    }

    private fun rotated(list: List<Song>, shift: Int): List<Song> {
        if (list.isEmpty()) return emptyList()
        val index = shift.mod(list.size)
        return list.drop(index) + list.take(index)
    }
}

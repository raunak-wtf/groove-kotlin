package com.groove.music.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.pow

/** One search term the taste engine hunts candidates with. */
internal data class TasteSeed(val term: String, val artist: Boolean = false)

private fun key(song: Song) = song.title.trim().lowercase() to song.primaryArtist.name.trim().lowercase()

/**
 * Artist and genre affinity from recently searched songs. Newer entries carry
 * more weight: newest = 1.0, each older entry ×0.8. Featured artists count half.
 */
internal fun tasteAffinity(songs: List<RecentSong>): Pair<Map<String, Double>, Map<String, Double>> {
    val artists = HashMap<String, Double>()
    val genres = HashMap<String, Double>()
    val newest = songs.maxOfOrNull { it.at } ?: 0L
    songs.sortedByDescending { it.at }.forEachIndexed { index, recent ->
        val weight = 0.8.pow(index) * 0.5.pow(((newest - recent.at) / 60000L) / 5760.0)
        val song = recent.song
        artists.merge(song.primaryArtist.name.trim().lowercase(), weight, Double::plus)
        for (featured in song.artists) {
            artists.merge(featured.name.trim().lowercase(), weight * 0.5, Double::plus)
        }
        val genre = song.genre.trim().lowercase()
        if (genre.isNotBlank() && genre != "youtube") genres.merge(genre, weight, Double::plus)
    }
    return artists to genres
}

/** Up to [maxSeeds] terms: recent-song artists first, then engaged queries. */
internal fun tasteSeeds(
    queries: List<RecentQuery>,
    songs: List<RecentSong>,
    maxSeeds: Int = 3,
): List<TasteSeed> {
    val (artists, _) = tasteAffinity(songs)
    val artistSeeds = artists.entries
        .filter { it.value > 0.3 }
        .sortedByDescending { it.value }
        .take(maxSeeds)
        .map { TasteSeed(it.key, artist = true) }
    val covered = artistSeeds.mapTo(hashSetOf()) { it.term }
    val querySeeds = queries.sortedByDescending { it.at }
        .map { it.query.trim() }
        .filter { it.length >= 3 && !it.contains("://") && it.lowercase() !in covered }
        .distinctBy { it.lowercase() }
        .map { TasteSeed(it) }
    return (artistSeeds + querySeeds).take(maxSeeds)
}

/**
 * Score a candidate against the affinity maps. Matched artist ≫ matched genre
 * ≫ liked ≫ popularity; anything the user already searched is damped so the
 * mix leans toward discoveries without hiding repeats completely.
 */
internal fun tasteScore(
    song: Song,
    artists: Map<String, Double>,
    genres: Map<String, Double>,
    recentIds: Set<String>,
    recentKeys: Set<Pair<String, String>>,
): Double {
    var score = artists[song.primaryArtist.name.trim().lowercase()] ?: 0.0
    for (featured in song.artists) {
        score += (artists[featured.name.trim().lowercase()] ?: 0.0) * 0.5
    }
    val genre = song.genre.trim().lowercase()
    if (genre.isNotBlank() && genre != "youtube") score += genres[genre] ?: 0.0
    if (song.liked) score += 0.25
    if (song.id in recentIds || key(song) in recentKeys) score -= 2.0
    score += song.plays.coerceAtMost(2000) / 4000.0
    return score
}

/**
 * Rank per-seed candidates: each seed list is scored and sorted, seeds are
 * interleaved round-robin so one taste never dominates, and duplicates by id
 * or recording are dropped.
 */
internal fun tastePicks(
    perSeed: List<List<Song>>,
    artists: Map<String, Double>,
    genres: Map<String, Double>,
    recentIds: Set<String>,
    recentKeys: Set<Pair<String, String>>,
    limit: Int = 12,
): List<Song> {
    val scored = perSeed.map { seedList ->
        seedList.map { it to tasteScore(it, artists, genres, recentIds, recentKeys) }
            .sortedByDescending { it.second }
            .take(limit)
    }
    val seenIds = HashSet<String>()
    val seenKeys = HashSet<Pair<String, String>>()
    val result = ArrayList<Song>(limit)
    val deepest = scored.maxOfOrNull { it.size } ?: 0
    outer@ for (round in 0 until deepest) {
        for (seed in scored) {
            if (result.size >= limit) break@outer
            val (song, _) = seed.getOrNull(round) ?: continue
            if (!seenIds.add(song.id)) continue
            if (!seenKeys.add(key(song))) continue
            result.add(song)
        }
    }
    return result
}

/**
 * TasteMaker — Groove's local recommendation engine. It learns from the
 * searches the user actually engaged with (queries + played songs) and builds
 * a rotating "Taste maker" shelf from YouTube and the Groove catalogue.
 */
class TasteMaker(
    private val store: RecentSearchStore,
    private val api: GrooveApi,
    private val offline: () -> Boolean,
    private val downloaded: () -> Map<String, DownloadedSong>,
) {
    private val mutex = Mutex()
    private var cache: List<Song> = emptyList()
    private var cachedAt = 0L

    suspend fun picks(force: Boolean = false, limit: Int = 12): List<Song> = mutex.withLock {
        val cutoff = System.currentTimeMillis() - 30L * 86400000
        val queries = store.queries.value.filter { it.at >= cutoff }
        val songs = store.songs.value.filter { it.at >= cutoff }
        if (queries.isEmpty() && songs.isEmpty()) return emptyList()
        if (offline()) return localPicks(songs, limit)
        if (!force && cache.isNotEmpty() && System.currentTimeMillis() - cachedAt < TTL_MS) return cache

        val seeds = tasteSeeds(queries, songs)
        if (seeds.isEmpty()) return cache
        val (artists, genres) = tasteAffinity(songs)
        val recentIds = songs.mapTo(hashSetOf()) { it.song.id }
        val recentKeys = songs.mapTo(hashSetOf()) { key(it.song) }

        val slots = Semaphore(2)
        val perSeed = coroutineScope {
            seeds.map { seed ->
                async(Dispatchers.IO) {
                    slots.withPermit { optionalFeed { candidates(seed) }.orEmpty() }
                }
            }.awaitAll()
        }
        val picks = tastePicks(perSeed, artists, genres, recentIds, recentKeys, limit)
        if (picks.isNotEmpty()) {
            cache = picks
            cachedAt = System.currentTimeMillis()
            picks
        } else {
            cache
        }
    }

    /** Search per seed: artist searches go through the compilation filters. */
    private suspend fun candidates(seed: TasteSeed): List<Song> = withContext(Dispatchers.IO) {
        // YouTubeSource.search tries the YouTube Music API first and falls back to
        // public results — the same path the song radio uses.
        val query = if (seed.artist) "${seed.term} songs" else seed.term
        val source = optionalFeed { YouTubeSource.search(query) }.orEmpty()
        val youtube = if (seed.artist) {
            MusicCatalog.artistPicks("", seed.term, source)
        } else {
            MusicCatalog.radioSingles("", source)
        }
        val catalog = optionalFeed { api.search(seed.term).songs }.orEmpty()
        youtube.map { it.asSong() } + catalog
    }

    /** Offline: score downloaded songs against the same affinity maps. */
    private fun localPicks(songs: List<RecentSong>, limit: Int): List<Song> {
        val (artists, genres) = tasteAffinity(songs)
        val recentIds = songs.mapTo(hashSetOf()) { it.song.id }
        val recentKeys = songs.mapTo(hashSetOf()) { key(it.song) }
        return downloaded().values.map { it.song }
            .sortedByDescending { tasteScore(it, artists, genres, recentIds, recentKeys) }
            .take(limit)
    }

    companion object {
        private const val TTL_MS = 10 * 60 * 1000L
    }
}

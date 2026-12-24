package com.groove.music.data

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal fun freshHomeData(saved: Long, now: Long, ttl: Long) =
    saved > 0 && now - saved in 0 until ttl

internal fun HomeFeed.hasSongs() = listOf(
    forYou, trending, recentPlays, newReleases, discover, radio, onRepeat, radar, mood,
).any { it.isNotEmpty() }

internal suspend fun <T> optionalFeed(request: suspend () -> T): T? = try {
    request()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

class HomeRepository(
    private val api: GrooveApi,
    private val session: SessionStore,
    private val json: Json,
) {
    private fun cached(token: String): HomeFeedBundle? {
        val raw = session.shelves.read(CACHE_KEY, token) ?: return null
        return runCatching {
            val bundle = json.decodeFromString(HomeFeedBundle.serializer(), raw)
            bundle.copy(mixes = YouTubeHome.mixes(bundle.groove, bundle.youtube))
        }.getOrNull()
    }

    suspend fun load(
        hour: Int,
        force: Boolean = false,
        onUpdate: (HomeFeedBundle) -> Unit = {},
    ): HomeFeedBundle {
        val token = session.token() ?: throw CancellationException("Signed out")
        suspend fun checkSession() {
            currentCoroutineContext().ensureActive()
            if (session.token() != token || api.offline()) throw CancellationException("Session changed")
        }
        val cached = withContext(Dispatchers.IO) { optionalFeed { cached(token) } }
        checkSession()
        if (cached != null) onUpdate(cached)
        val now = System.currentTimeMillis()
        val reuseGroove = !force && cached != null && freshHomeData(cached.cachedAt, now, 60_000)
        val reuseYoutube = !force && cached != null && freshHomeData(cached.youtubeAt, now, 15 * 60_000L)
        if (reuseGroove && reuseYoutube) return checkNotNull(cached)

        val live = if (reuseGroove) cached?.groove else optionalFeed { api.home(hour) }
        checkSession()
        // Only fall back to the paged endpoint when the main feed is unavailable.
        val popular = if (live == null && cached == null) {
            optionalFeed { api.songs(limit = 24, sort = "popular") }.orEmpty()
        } else emptyList()
        checkSession()
        val groove = live ?: cached?.groove ?: HomeFeed(trending = popular.take(16), discover = popular.drop(4))
        var youtube = cached?.youtube ?: YouTubeHomeFeed()
        val grooveTime = if (!reuseGroove && live != null) System.currentTimeMillis() else cached?.cachedAt ?: 0L
        var youtubeTime = cached?.youtubeAt ?: 0L
        fun bundle() = HomeFeedBundle(groove, youtube, YouTubeHome.mixes(groove, youtube), grooveTime, youtubeTime)
        if (groove.hasSongs() || cached != null) onUpdate(bundle())

        if (!reuseYoutube) {
            val fresh = optionalFeed {
                YouTubeHome.fetch { progress ->
                    if (session.token() == token && progress.sections.isNotEmpty()) {
                        youtube = mergeHomeSections(progress, cached?.youtube)
                        onUpdate(bundle())
                    }
                }
            }
            if (fresh != null && fresh.sections.isNotEmpty()) youtubeTime = System.currentTimeMillis()
        }
        checkSession()
        if (live == null && popular.isEmpty() && youtube.sections.isEmpty() && cached == null) {
            throw IOException("Couldn’t load music. Check your connection and try again.")
        }
        val result = bundle()
        if (cached == null || grooveTime != cached.cachedAt || youtubeTime != cached.youtubeAt) {
            withContext(Dispatchers.IO) {
                // Mixes duplicate up to 120 tracks and can be rebuilt from the shelves.
                val raw = json.encodeToString(HomeFeedBundle.serializer(), result.copy(mixes = emptyList()))
                checkSession()
                optionalFeed { session.shelves.save(CACHE_KEY, token, raw) }
            }
        }
        checkSession()
        onUpdate(result)
        if (cached != null && live == null && youtubeTime == cached.youtubeAt) {
            throw IOException("Couldn’t refresh. Showing saved music.")
        }
        return result
    }

    suspend fun loadChip(params: String?): YouTubeHomeFeed? = optionalFeed { YouTubeHome.fetchChip(params) }

    companion object {
        private const val CACHE_KEY = "home-feed-v1"
    }
}

internal fun mergeHomeSections(fresh: YouTubeHomeFeed, cached: YouTubeHomeFeed?): YouTubeHomeFeed {
    if (cached == null) return fresh
    val sections = (fresh.sections + cached.sections).distinctBy { it.title }
    return YouTubeHome.buildFeed(sections.map { it.title to it.songs }, fresh.chips)
}

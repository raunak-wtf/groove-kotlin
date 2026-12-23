package com.groove.music.data

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class HomeRepository(
    private val api: GrooveApi,
    private val session: SessionStore,
    private val json: Json,
) {
    fun cached(): HomeFeedBundle? {
        val token = session.token() ?: return null
        val raw = session.shelves.read(CACHE_KEY, token) ?: return null
        return runCatching {
            json.decodeFromString(HomeFeedBundle.serializer(), raw)
        }.getOrNull()
    }

    private fun save(bundle: HomeFeedBundle) {
        val token = session.token() ?: return
        runCatching {
            session.shelves.save(
                CACHE_KEY,
                token,
                json.encodeToString(HomeFeedBundle.serializer(), bundle),
            )
        }
    }

    suspend fun load(
        hour: Int,
        onUpdate: (HomeFeedBundle) -> Unit = {},
    ): HomeFeedBundle = coroutineScope {
        val cached = withContext(Dispatchers.IO) { cached() }
        val grooveDeferred = async { runCatching { api.home(hour) }.getOrNull() }
        val popularDeferred = async { runCatching { api.songs(limit = 24, sort = "popular") }.getOrNull() }
        val groove = grooveDeferred.await()
        val popular = popularDeferred.await().orEmpty()
        val baseGroove = groove ?: cached?.groove ?: HomeFeed()
        val finalGroove = if (popular.isNotEmpty()) {
            baseGroove.copy(
                trending = baseGroove.trending.ifEmpty { popular.take(16) },
                discover = baseGroove.discover.ifEmpty { popular.drop(4).take(12) },
            )
        } else {
            baseGroove
        }
        var latest = HomeFeedBundle(
            groove = finalGroove,
            youtube = cached?.youtube ?: YouTubeHomeFeed(),
            mixes = cached?.mixes.orEmpty(),
            cachedAt = cached?.cachedAt ?: 0L,
        )
        var youtubeLoaded = false
        if (api.offline()) throw kotlinx.coroutines.CancellationException("Offline")
        val youtube = runCatching {
            YouTubeHome.fetch { progress ->
                youtubeLoaded = true
                val mixes = runCatching { YouTubeHome.mixes(finalGroove, progress) }
                    .getOrElse { cached?.mixes.orEmpty() }
                latest = HomeFeedBundle(
                    groove = finalGroove,
                    youtube = progress,
                    mixes = mixes,
                    cachedAt = System.currentTimeMillis(),
                )
                onUpdate(latest)
            }
        }.getOrNull()
        if (groove == null && popular.isEmpty() && youtube == null && cached == null) {
            throw IOException("Couldn’t reach Groove or YouTube")
        }
        val finalYoutube = youtube ?: cached?.youtube ?: YouTubeHomeFeed()
        val finalMixes = runCatching { YouTubeHome.mixes(finalGroove, finalYoutube) }
            .getOrElse { cached?.mixes.orEmpty() }
        latest = HomeFeedBundle(
            groove = finalGroove,
            youtube = finalYoutube,
            mixes = finalMixes,
            cachedAt = System.currentTimeMillis(),
        )
        if (groove != null || popular.isNotEmpty() || youtubeLoaded) {
            withContext(Dispatchers.IO) { save(latest) }
        }
        onUpdate(latest)
        latest
    }

    suspend fun loadChip(params: String?): YouTubeHomeFeed? =
        runCatching { YouTubeHome.fetchChip(params) }.getOrNull()

    companion object {
        private const val CACHE_KEY = "home-feed-v1"
    }
}

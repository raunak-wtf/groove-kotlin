package com.groove.music

import com.groove.music.data.freshHomeData
import com.groove.music.data.mergeHomeSections
import com.groove.music.data.optionalFeed
import com.groove.music.data.ArtistRef
import com.groove.music.data.HomeFeed
import com.groove.music.data.HomeFeedBundle
import com.groove.music.data.Song
import com.groove.music.data.YouTubeHome
import com.groove.music.data.YouTubeTrack
import com.groove.music.data.toGrooveSong
import com.metrolist.innertubex.pages.ArtistRef as PageArtistRef
import com.metrolist.innertubex.pages.SongItem
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeHomeTest {
    private fun item(id: String, title: String, artist: String, seconds: Int? = 180) = SongItem(
        id,
        title,
        "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        listOf(PageArtistRef(artist, "channel-$id")),
        null,
        seconds,
        false,
        null,
        null,
    )

    private fun local(id: String, title: String) = Song(
        id = id,
        title = title,
        audioFileId = "audio-$id",
        primaryArtist = ArtistRef("artist-$id", "Groove Artist"),
    )

    @Test fun feedConversionBuildsSectionsQuickPicksAndCharts() {
        val feed = YouTubeHome.buildFeed(
            listOf(
                "Trending on YouTube" to listOf(
                    item("aaaaaaaaaaa", "First", "Artist A").toGrooveSong()!!,
                    item("bbbbbbbbbbb", "Second", "Artist B").toGrooveSong()!!,
                ),
                "Chill & lo-fi" to listOf(
                    item("ccccccccccc", "Third", "Artist C").toGrooveSong()!!,
                    item("ddddddddddd", "Fourth", "Artist D").toGrooveSong()!!,
                ),
            ),
        )
        assertEquals(2, feed.sections.size)
        assertEquals(4, feed.quickPicks.size)
        assertEquals("yt:aaaaaaaaaaa", feed.sections.first().songs.first().id)
        assertEquals("Artist A", feed.sections.first().songs.first().primaryArtist.name)
        assertEquals(2, feed.charts.size)
        assertEquals(4, feed.artists.size)
        assertTrue(feed.chips.isNotEmpty())
    }

    @Test fun automaticMixesUseFeedSectionsAndLocalTaste() {
        val yt = listOf(
            YouTubeTrack("aaaaaaaaaaa", "Chill One", "A", "3:00").asSong(),
            YouTubeTrack("bbbbbbbbbbb", "Chill Two", "B", "3:10").asSong(),
            YouTubeTrack("ccccccccccc", "Party One", "C", "2:50").asSong(),
            YouTubeTrack("ddddddddddd", "Party Two", "D", "3:20").asSong(),
        )
        val feed = YouTubeHome.buildFeed(
            listOf(
                "Trending on YouTube" to yt.take(2),
                "Chill & lo-fi" to yt.take(2),
                "Party & energy" to yt.drop(2),
                "Love songs" to yt.reversed().take(2),
            ),
        )
        val groove = HomeFeed(forYou = listOf(local("one", "Local One"), local("two", "Local Two")))
        val mixes = YouTubeHome.buildMixes(groove, feed, emptyMap())
        assertTrue(mixes.any { it.id == "daily" && it.songs.any { song -> song.id == "one" } })
        assertTrue(mixes.any { it.id == "chill" && it.songs.isNotEmpty() })
        assertTrue(mixes.any { it.id == "energy" && it.songs.isNotEmpty() })
        assertTrue(mixes.all { it.songs.isNotEmpty() })
    }

    @Test fun cachedHomeBundleRoundTrips() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val song = YouTubeTrack("aaaaaaaaaaa", "Cached", "Artist", "3:00").asSong()
        val bundle = HomeFeedBundle(
            groove = HomeFeed(forYou = listOf(local("one", "Local One"))),
            youtube = YouTubeHome.buildFeed(listOf("Trending on YouTube" to listOf(song))),
            mixes = listOf(com.groove.music.data.HomeMix("daily", "Daily Mix", "Groove + YouTube picks", listOf(song))),
            cachedAt = 1234L,
        )
        val raw = json.encodeToString(HomeFeedBundle.serializer(), bundle)
        val decoded = json.decodeFromString(HomeFeedBundle.serializer(), raw)
        assertEquals(bundle.youtube.quickPicks.map { it.id }, decoded.youtube.quickPicks.map { it.id })
        assertEquals(bundle.mixes.first().songs.map { it.id }, decoded.mixes.first().songs.map { it.id })
        assertEquals(1234L, decoded.cachedAt)
    }

    @Test fun cacheExpiresAndRejectsClockRollback() {
        assertTrue(freshHomeData(100, 159, 60))
        assertTrue(!freshHomeData(100, 160, 60))
        assertTrue(!freshHomeData(100, 99, 60))
        assertTrue(!freshHomeData(0, 1, 60))
    }

    @Test fun partialUpdateKeepsUnavailableShelves() {
        val old = YouTubeHome.buildFeed(listOf("A" to listOf(local("1","Old")), "B" to listOf(local("2","Keep"))))
        val fresh = YouTubeHome.buildFeed(listOf("A" to listOf(local("3","New"))))
        assertEquals(listOf("3","2"), mergeHomeSections(fresh, old).sections.map { it.songs.first().id })
    }

    @Test(expected = kotlinx.coroutines.CancellationException::class)
    fun optionalRequestsRespectCancellation() {
        kotlinx.coroutines.runBlocking { optionalFeed<Unit> { throw kotlinx.coroutines.CancellationException() } }
    }
}

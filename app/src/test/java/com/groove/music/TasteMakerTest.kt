package com.groove.music

import com.groove.music.data.ArtistRef
import com.groove.music.data.RecentQuery
import com.groove.music.data.RecentSong
import com.groove.music.data.Song
import com.groove.music.data.SongArtist
import com.groove.music.data.insertRecentQuery
import com.groove.music.data.insertRecentSong
import com.groove.music.data.tasteAffinity
import com.groove.music.data.tastePicks
import com.groove.music.data.tasteScore
import com.groove.music.data.tasteSeeds
import org.junit.Assert.*
import org.junit.Test

class TasteMakerTest {
    @Test fun twoSkipsAdjustOnlyGeneratedRuns() {
        val queue = listOf(song("1","One","A","Rap"),song("2","Two","A","Rap"),
            song("3","Three","B","Rap"),song("4","Four","C","Soul"))
        val skipped = queue.take(2)
        val generated = setOf("3","4")
        assertEquals(3, com.groove.music.data.alternative(queue,1,skipped,generated))
        assertNull(com.groove.music.data.alternative(queue,1,skipped.take(1),generated))
        assertNull(com.groove.music.data.alternative(queue,1,skipped,setOf("4")))
        assertNull(com.groove.music.data.alternative(queue,1,skipped,setOf("3")))
        assertNull(com.groove.music.data.alternative(queue,3,skipped,generated))
    }

    private fun song(
        id: String,
        title: String,
        artist: String,
        genre: String = "",
        liked: Boolean = false,
        plays: Int = 0,
        featured: List<String> = emptyList(),
    ) = Song(
        id = id,
        title = title,
        audioFileId = "file",
        genre = genre,
        plays = plays,
        primaryArtist = ArtistRef("$id-artist", artist),
        artists = featured.map { SongArtist("$it-id", it) },
        liked = liked,
    )

    @Test fun recentQueriesDedupeCaseInsensitivelyAndKeepNewestFirst() {
        var list = insertRecentQuery(emptyList(), "Arijit singh", 100)
        list = insertRecentQuery(list, "kesariya", 200)
        list = insertRecentQuery(list, "ARIJIT SINGH", 300)
        assertEquals(listOf("ARIJIT SINGH", "kesariya"), list.map { it.query })

        list = insertRecentQuery(list, "https://youtu.be/abc", 400)
        list = insertRecentQuery(list, "k", 500)
        assertEquals(2, list.size)

        val big = (1..12).fold(emptyList<RecentQuery>()) { acc, i -> insertRecentQuery(acc, "q$i", 1000L + i) }
        assertEquals(10, big.size)
        assertEquals("q12", big.first().query)
        assertEquals("q3", big.last().query)
    }

    @Test fun recentSongsDedupeByIdAndCap() {
        var list = insertRecentSong(emptyList(), song("a", "Night", "Mira"), 100)
        list = insertRecentSong(list, song("b", "Dawn", "Ash"), 200)
        list = insertRecentSong(list, song("a", "Night", "Mira"), 300)
        assertEquals(listOf("a", "b"), list.map { it.song.id })
        assertEquals(300L, list.first().at)

        val big = (1..25).fold(emptyList<RecentSong>()) { acc, i -> insertRecentSong(acc, song("s$i", "T$i", "A$i"), 1000L + i) }
        assertEquals(20, big.size)
        assertEquals("s25", big.first().song.id)
    }

    @Test fun affinityWeightsNewerSearchesMoreThanOlderOnes() {
        val songs = listOf(
            RecentSong(song("a", "Night", "Mira", "Soul"), at = 100),
            RecentSong(song("b", "Dawn", "Ash", "Pop"), at = 200),
        )
        val (artists, genres) = tasteAffinity(songs)
        assertEquals(1.0, artists["ash"]!!, 1e-9)
        assertEquals(0.8, artists["mira"]!!, 1e-9)
        assertEquals(1.0, genres["pop"]!!, 1e-9)
        assertEquals(0.8, genres["soul"]!!, 1e-9)
    }

    @Test fun featuredArtistsCountHalfAndIgnoredGenresAreSkipped() {
        val s = song("x", "Duet", "Mira", genre = "YouTube", featured = listOf("Ash"))
        val (artists, genres) = tasteAffinity(listOf(RecentSong(s, 10)))
        assertEquals(1.0, artists["mira"]!!, 1e-9)
        assertEquals(0.5, artists["ash"]!!, 1e-9)
        assertTrue(genres.isEmpty())
    }

    @Test fun seedsPreferSearchedArtistsThenEngagedQueries() {
        val queries = listOf(
            RecentQuery("party songs", 300),
            RecentQuery("https://youtu.be/x", 400),
        )
        val songs = listOf(RecentSong(song("a", "Night", "Mira"), 100))
        val seeds = tasteSeeds(queries, songs)
        assertEquals(listOf("mira"), seeds.filter { it.artist }.map { it.term })
        assertEquals("party songs", seeds.last().term)
        assertFalse(seeds.last().artist)
        assertTrue(seeds.none { it.term.contains("://") })
    }

    @Test fun seedsCapAtThree() {
        val songs = listOf(
            RecentSong(song("a", "A", "Mira"), 300),
            RecentSong(song("b", "B", "Ash"), 200),
            RecentSong(song("c", "C", "Rhea"), 100),
        )
        val seeds = tasteSeeds(listOf(RecentQuery("lofi", 50)), songs)
        assertEquals(3, seeds.size)
        assertTrue(seeds.all { it.artist })
    }

    @Test fun scoreRewardsAffinityAndDampsAlreadySearched() {
        val artists = mapOf("mira" to 1.0)
        val genres = mapOf("soul" to 0.5)
        val match = song("a", "Night", "Mira", "Soul", liked = true, plays = 100)
        val stranger = song("b", "Dawn", "Ash", "Pop", plays = 100)
        val scoreMatch = tasteScore(match, artists, genres, emptySet(), emptySet())
        val scoreStranger = tasteScore(stranger, artists, genres, emptySet(), emptySet())
        assertTrue(scoreMatch > scoreStranger)

        // An exact re-suggestion is damped below an unmatched stranger.
        val damped = tasteScore(match, artists, genres, setOf("a"), emptySet())
        assertTrue(damped < scoreStranger)

        // Same damped again: liked and plays still keep their small contributions.
        val dampedRecording = tasteScore(match, artists, genres, emptySet(), setOf("night" to "mira"))
        assertTrue(dampedRecording < scoreStranger)
    }

    @Test fun picksInterleaveSeedsDedupeAndCap() {
        val artists = mapOf("mira" to 1.0)
        val seedA = listOf(song("a1", "A1", "Mira"), song("a2", "A2", "Other"))
        val seedB = listOf(song("b1", "B1", "Mira"), song("a1", "A1", "Mira"))
        val picks = tastePicks(listOf(seedA, seedB), artists, emptyMap(), emptySet(), emptySet(), limit = 3)
        assertEquals(listOf("a1", "b1", "a2"), picks.map { it.id })
    }

    @Test fun picksDropDuplicateRecordingsAcrossSeeds() {
        val one = song("c1", "Same Song", "Mira")
        val two = song("c2", " Same song ", "MIRA")
        val picks = tastePicks(listOf(listOf(one), listOf(two)), emptyMap(), emptyMap(), emptySet(), emptySet(), limit = 4)
        assertEquals(1, picks.size)
    }

    @Test fun picksStayBalancedAcrossSeeds() {
        val seedA = (1..8).map { song("a$it", "A$it", "Mira") }
        val seedB = (1..8).map { song("b$it", "B$it", "Ash") }
        val picks = tastePicks(listOf(seedA, seedB), emptyMap(), emptyMap(), emptySet(), emptySet(), limit = 4)
        assertEquals(listOf("a1", "b1", "a2", "b2"), picks.map { it.id })
    }
}

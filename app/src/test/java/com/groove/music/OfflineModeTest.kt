package com.groove.music

import com.groove.music.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class OfflineModeTest {
    private val song = Song("id", "Rain", audioFileId = "audio", primaryArtist = ArtistRef("a", "Asha"))
    private val cloud = song.copy(id = "cloud")
    private val files = mapOf(song.id to DownloadedSong(song, "test"))

    @Test fun coldOfflineAndManualOverride() {
        val policy = ModePolicy(Mode(false, false), CoroutineScope(Dispatchers.Unconfined)) {}
        assertTrue(policy.mode.value.offline)
        policy.manual(true)
        policy.network(true)
        assertTrue(policy.mode.value.offline)
        policy.manual(false)
        assertFalse(policy.mode.value.offline)
    }

    @Test fun handoffCancelsPendingChangeAndDuplicateEventsDoNotExtendDelay() {
        val timers = mutableListOf<Pair<Long, CompletableDeferred<Unit>>>()
        val policy = ModePolicy(Mode(true, false), CoroutineScope(Dispatchers.Unconfined)) {
            val timer = CompletableDeferred<Unit>()
            timers.add(it to timer)
            timer.await()
        }
        policy.network(false)
        policy.network(true)
        timers.first().second.complete(Unit)
        assertFalse(policy.mode.value.offline)
        policy.network(false)
        policy.network(false)
        assertEquals(2, timers.size)
        assertEquals(3000L, timers.last().first)
        timers.last().second.complete(Unit)
        assertTrue(policy.mode.value.offline)
        policy.network(true)
        assertEquals(5000L, timers.last().first)
        policy.network(false)
        timers.last().second.complete(Unit)
        assertTrue(policy.mode.value.offline)
        policy.network(true)
        timers.last().second.complete(Unit)
        assertFalse(policy.mode.value.offline)
    }

    @Test fun queuePreservesRepeatedTracksAndTheActiveOccurrence() {
        val result = localQueue(listOf(cloud, song, cloud, song), 3, files)!!
        assertEquals(listOf(0, 2), result.removed)
        assertEquals(listOf(song, song), result.songs)
        assertEquals(1, result.index)
    }

    @Test fun unavailableStreamNeverAutoplaysAnotherSong() {
        assertNull(localQueue(listOf(cloud, song), 0, files))
        assertNull(localQueue(listOf(song.copy(audioFileId = "replaced")), 0, files))
        assertNull(localQueue(emptyList(), 0, files))
    }

    @Test fun localSearchAndPlaylistExcludeCloudOnlyAndReplacedAudio() {
        val offline = listOf(cloud, song.copy(audioFileId = "other"), song).availableIn(files)
        assertEquals(listOf(song), offline.matching(" RAIN "))
        assertEquals(listOf(song), offline.matching("asha"))
        assertTrue(offline.matching("other").isEmpty())
    }

    @Test fun accountBoundDownloadsPreserveOnlyKnownLegacyOwner() {
        assertEquals("", downloadSuffix("alice", "alice"))
        assertNotEquals("", downloadSuffix(null, "alice"))
        assertNotEquals("", downloadSuffix("bob", "alice"))
        assertNotEquals(downloadSuffix("bob", ""), downloadSuffix(null, ""))
        assertEquals(downloadSuffix("bob", ""), downloadSuffix("bob", "alice"))
        assertNotEquals(downloadSuffix("alice", ""), downloadSuffix("bob", ""))
    }

    @Test fun activeStreamSurvivesBriefHandoffButManualOfflineStillWins() {
        val timers = mutableListOf<CompletableDeferred<Unit>>()
        val policy = ModePolicy(Mode(true, false), CoroutineScope(Dispatchers.Unconfined)) {
            assertEquals(15_000L, it)
            val timer = CompletableDeferred<Unit>()
            timers += timer
            timer.await()
        }
        try {
            PlaybackPriority.observe(true, false, 24_000, 1f)
            policy.network(false)
            assertTrue(policy.switchingNetwork)
            assertFalse(policy.mode.value.offline)
            policy.network(true)
            timers.first().complete(Unit)
            assertFalse(policy.switchingNetwork)
            assertFalse(policy.mode.value.offline)
            policy.network(false)
            policy.manual(true)
            assertTrue(policy.mode.value.offline)
            assertFalse(policy.switchingNetwork)
            policy.manual(false)
            timers.last().complete(Unit)
            assertTrue(policy.mode.value.offline)
        } finally {
            PlaybackPriority.observe(false, false, 0, 1f)
        }
    }
}

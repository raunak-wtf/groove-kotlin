package com.groove.music

import com.groove.music.data.interruptedDownloads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRecoveryTest {
    @Test fun clearsMissingAndFinishedJobsButKeepsWaitingAndActiveTransfers() {
        val restored = mapOf("wifi" to "1", "running" to "2", "missing" to "3", "finished" to "4")
        assertEquals(
            listOf("missing", "finished"),
            interruptedDownloads(restored, restored, restored.keys, setOf("1", "2")),
        )
    }

    @Test fun staleQueryCannotClearRequeuedOrNewSongsOrResurrectCancelledOnes() {
        val restored = mapOf("requeued" to "1", "cancelled" to "2")
        val current = mapOf("requeued" to "3", "new" to "4")
        assertTrue(interruptedDownloads(restored, current, current.keys, emptySet()).isEmpty())
    }

    @Test fun workWithoutSongMetadataCannotMakeProgress() {
        val restored = mapOf("valid" to "1", "missing" to "2")
        assertEquals(
            listOf("missing"),
            interruptedDownloads(restored, restored, setOf("valid"), setOf("1", "2")),
        )
    }
}

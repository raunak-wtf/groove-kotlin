package com.groove.music

import com.groove.music.playback.AutoplayRequests
import com.groove.music.playback.DownloadChoice
import java.io.IOException
import java.io.InterruptedIOException
import org.junit.Assert.*
import org.junit.Test

class PlaybackDecisionsTest {
    @Test fun emptyRadioResultDoesNotTriggerRequestsAtEveryPlaybackTick() {
        val gate = AutoplayRequests()
        var requests = 0
        repeat(50) {
            gate.begin(resume = false)?.let {
                requests++
                gate.finish(it)
            }
        }
        assertEquals(1, requests)
        assertFalse(gate.canPrefetch)
        assertTrue(requireNotNull(gate.begin(resume = true)).resume)
    }

    @Test fun reachingTheEndUsesTheInFlightRequest() {
        val gate = AutoplayRequests()
        val request = requireNotNull(gate.begin(resume = false))
        assertFalse(request.resume)
        assertNull(gate.begin(resume = true))
        assertTrue(request.resume)
        assertTrue(gate.current(request))
    }

    @Test fun changingTracksInvalidatesLateResultsWithoutCancellingTheNewRequest() {
        val gate = AutoplayRequests()
        val old = requireNotNull(gate.begin(resume = false))
        gate.changeTrack()
        assertFalse(gate.current(old))
        val next = requireNotNull(gate.begin(resume = false))
        gate.finish(old)
        assertTrue(gate.current(next))
        assertTrue(gate.loading)
    }

    @Test fun unreadableDownloadAllowsStreamingAndStaysOnStreamForSeeks() {
        val choice = DownloadChoice()
        assertNull(choice.open<String>(0, offline = false) { throw IOException("offline key") })
        assertNull(choice.open<String>(123, offline = false) { error("must stay on stream") })
    }

    @Test fun offlineModeCancellationAndMidstreamErrorsNeverTriggerFallback() {
        assertThrows(IOException::class.java) {
            DownloadChoice().open<String>(0, offline = true) { throw IOException() }
        }
        assertThrows(InterruptedIOException::class.java) {
            DownloadChoice().open<String>(0, offline = false) { throw InterruptedIOException() }
        }
        assertThrows(IOException::class.java) {
            DownloadChoice().open<String>(10, offline = false) { throw IOException() }
        }
        val choice = DownloadChoice()
        assertEquals("local", choice.open(0, offline = false) { "local" })
        assertThrows(IOException::class.java) { choice.open<String>(123, offline = false) { null } }
    }
}

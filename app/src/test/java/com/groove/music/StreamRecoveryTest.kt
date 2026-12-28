package com.groove.music

import com.groove.music.data.*
import com.groove.music.playback.isUnavailableRecording
import com.groove.music.playback.streamRetryDelay
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.StreamResolveException.Reason
import java.io.IOException
import java.io.InterruptedIOException
import org.junit.Assert.*
import org.junit.Test

class StreamRecoveryTest {
    @Test fun temporaryResolverFailuresKeepCurrentTrackAndBackOff() {
        for (reason in listOf(Reason.NETWORK, Reason.UNKNOWN, Reason.NO_PLAYABLE_STREAM)) {
            val error = playerFailure(StreamResolveException(reason, "test", IOException()))
            assertFalse(error.isUnavailableRecording())
            assertEquals(400L, streamRetryDelay(error, 1))
            assertEquals(1200L, streamRetryDelay(error, 2))
            assertNull(streamRetryDelay(error, 3))
        }
    }

    @Test fun confirmedUnavailableIsPreservedThroughWrapping() {
        for (reason in listOf(Reason.UNAVAILABLE, Reason.AGE_RESTRICTED, Reason.NO_PLAYABLE_STREAM)) {
            val error = IOException(playerFailure(StreamResolveException(reason, "test")))
            assertTrue(error.isUnavailableRecording())
            assertNull(streamRetryDelay(error, 1))
        }
    }

    @Test fun failedRenewalAllowsOnlyOneFreshReopen() {
        val error = StreamRenewalFailed()
        assertFalse(error.isUnavailableRecording())
        assertEquals(1500L, streamRetryDelay(error, 1))
        assertNull(streamRetryDelay(error, 2))
    }

    @Test fun cancellationStopsLookupBeforeNextProfile() {
        var attempts = 0
        assertThrows(InterruptedIOException::class.java) {
            firstPlayable(listOf(1, 2)) { attempts++; throw InterruptedIOException() }
        }
        assertEquals(1, attempts)
    }
}

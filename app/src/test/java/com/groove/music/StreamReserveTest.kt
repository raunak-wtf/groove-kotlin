package com.groove.music

import com.groove.music.playback.PlaybackHealth
import com.groove.music.playback.StreamReserve
import org.junit.Assert.*
import org.junit.Test

class StreamReserveTest {
    @Test fun fastStartAndShortBoundOnExtraStartupWait() {
        val reserve = StreamReserve()
        assertTrue(reserve.ready(1, null, 6000, 0))
        assertFalse(reserve.ready(2, null, 1500, 1000))
        assertFalse(reserve.ready(2, null, 2200, 1999))
        assertTrue(reserve.ready(2, null, 2200, 2000))
        assertTrue(reserve.ready(2, null, 1500, 5000))
    }

    @Test fun onlyDistinctRecentStallsIncreaseRecoveryReserve() {
        val reserve = StreamReserve()
        assertFalse(reserve.ready(1, 1000, 4999, 7000))
        assertFalse(reserve.ready(1, 1000, 6300, 7100))
        assertTrue(reserve.ready(1, 1000, 8000, 7200))
        assertFalse(reserve.ready(1, 15000, 8000, 16000))
        assertTrue(reserve.ready(1, 15000, 12000, 16100))
        assertTrue(reserve.ready(1, 70000, 8000, 70800))
        assertTrue(reserve.ready(2, 72000, 8000, 72500))
    }

    @Test fun refillCannotWaitForeverForTheLargerReserve() {
        val reserve = StreamReserve()
        assertFalse(reserve.ready(1, 2000, 5500, 3100))
        assertTrue(reserve.ready(1, 2000, 5500, 4350))
        assertFalse(reserve.ready(1, 11000, 5500, 12000))
        assertTrue(reserve.ready(1, 11000, 5500, 14200))
    }

    private data class Playback(val stalls: Int, val elapsedMs: Long)

    // Feed the same 30 seconds of 320 kbps audio to both policies. Only the
    // start/resume gates differ. Include startup and pauses in the elapsed time.
    private fun simulate(arrivals: Map<Long, Long>, current: Boolean): Playback {
        val reserve = StreamReserve()
        var bytes = 0L
        var played = 0L
        var running = false
        var stalledAt: Long? = null
        var stalls = 0
        for (time in 0L..60000L step 50L) {
            bytes += arrivals[time] ?: 0L
            val bufferedMs = bytes / 40L
            if (!running) running = when {
                current -> reserve.ready(0, stalledAt, bufferedMs, time)
                stalledAt == null -> bufferedMs >= 900
                else -> bufferedMs >= 2500
            }
            if (running && bufferedMs < 50) {
                running = false
                stalledAt = time
                stalls++
            }
            if (running) {
                bytes -= 2000L
                played += 50L
                if (played == 30000L) return Playback(stalls, time + 50)
            }
        }
        error("Playback stopped")
    }

    @Test fun thirtySecondBurstyStreamDoesNotRepeatedlyStopAndRestart() {
        // 3-second bursts 200 ms late, followed by a healthy link.
        val burst = mapOf(0L to 120000L, 3200L to 120000L, 6400L to 120000L,
            9600L to 120000L, 12800L to 800000L)
        assertEquals(Playback(4, 30800), simulate(burst, false))
        assertEquals(Playback(0, 31000), simulate(burst, true))
        val fast = mapOf(0L to 1_200_000L)
        assertEquals(Playback(0, 30000L), simulate(fast, true))
    }

    @Test fun reportSeparatesSeeksFromRebuffersAndOutputGaps() {
        val health = PlaybackHealth()
        health.buffering(true, 0)
        health.buffering(false, 0)
        health.playing()
        health.seek()
        health.buffering(true, 5000)
        health.buffering(false, 5000)
        health.playing()
        health.buffering(true, 14500)
        health.buffering(true, 14500)
        health.underrun(21000)
        health.loadError()
        health.focusLost()
        val report = health.report("Groove", 12000)
        assertTrue(report.contains("Playback stalls · 1 (last at 14s)"))
        assertTrue(report.contains("Audio output gaps · 1 (21s buffered at last gap)"))
        assertTrue(report.contains("Load errors · 1"))
        assertTrue(report.contains("Audio focus interruptions · 1"))
    }
}

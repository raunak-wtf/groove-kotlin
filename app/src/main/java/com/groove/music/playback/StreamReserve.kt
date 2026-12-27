package com.groove.music.playback

import android.os.SystemClock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator

/** Media3 calls this repeatedly on the playback thread. Never block that thread. */
internal class StreamReserve {
    private var sequence = Long.MIN_VALUE
    private var previousStall = -1L
    private var rapidRepeat = false
    private var firstReady = -1L
    private var minimumRefilledAt = -1L

    fun ready(window: Long, stallAtMs: Long?, bufferedMs: Long, nowMs: Long): Boolean {
        if (sequence != window) {
            sequence = window
            previousStall = -1
            rapidRepeat = false
            firstReady = -1
        }
        if (stallAtMs == null) {
            // Give a fast connection a short chance to fetch beyond the cached intro.
            // A seek within a playing track should not incur a fresh startup delay.
            if (bufferedMs < 1500) return false
            if (firstReady < 0) firstReady = nowMs
            return bufferedMs >= 5500 || nowMs - firstReady >= 1000
        }
        if (stallAtMs != previousStall) {
            rapidRepeat = previousStall >= 0 && stallAtMs - previousStall in 1..45_000
            previousStall = stallAtMs
            minimumRefilledAt = -1L
        }
        // A repeated stall needs more runway. Do not wait indefinitely for
        // the larger target on a link delivering less than real-time audio.
        if (bufferedMs < 5000) return false
        if (minimumRefilledAt < 0) minimumRefilledAt = nowMs
        val target = if (rapidRepeat) 12_000L else 8_000L
        val extraWait = if (rapidRepeat) 2200L else 1250L
        return bufferedMs >= target || nowMs - minimumRefilledAt >= extraWait
    }
}

@UnstableApi
internal class MusicLoadControl private constructor(minMs: Int, maxMs: Int, bytes: Int) : DefaultLoadControl(
    DefaultAllocator(true, androidx.media3.common.C.DEFAULT_BUFFER_SEGMENT_SIZE),
    // Media3 takes a streaming/local pair for each duration. A queued HTTPS
    // item may be served from disk, so keep these policies aligned.
    minMs, minMs, maxMs, maxMs, 1500, 1500, 5000, 5000,
    bytes, true, true, 0, false, emptyMap(),
) {
    constructor(constrained: Boolean) : this(
        if (constrained) 32_000 else 45_000,
        if (constrained) 55_000 else 75_000,
        (if (constrained) 3 else 5) * 1024 * 1024,
    )

    private val reserve = StreamReserve()

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        if (!super.shouldStartPlayback(parameters)) return false
        if (!parameters.playWhenReady || parameters.targetLiveOffsetUs != androidx.media3.common.C.TIME_UNSET) return true
        val playable = (parameters.bufferedDurationUs / 1000.0 / parameters.playbackSpeed).toLong()
        return reserve.ready(parameters.mediaPeriodId.windowSequenceNumber,
            parameters.lastRebufferRealtimeMs.takeIf { parameters.rebuffering && it >= 0 },
            playable, SystemClock.elapsedRealtime())
    }
}

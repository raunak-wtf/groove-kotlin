package com.groove.music.playback

import com.groove.music.data.StreamRenewalFailed
import com.groove.music.data.YouTubeUnavailable
import java.io.IOException

internal fun Throwable.isUnavailableRecording() =
    generateSequence(this) { it.cause }.any { it is YouTubeUnavailable }

/** AudioInput already handles short reads and URL renewal. Bound full source reopens. */
internal fun streamRetryDelay(error: IOException, failures: Int): Long? = when {
    error.isUnavailableRecording() -> null
    error is StreamRenewalFailed -> if (failures == 1) 1_500L else null
    failures == 1 -> 400L
    failures == 2 -> 1_200L
    else -> null
}

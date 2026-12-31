package com.groove.music.playback

import java.io.IOException
import java.io.InterruptedIOException

/** Local and streamed copies can use different codecs. Choose once per Media3 source. */
internal class DownloadChoice {
    private var local: Boolean? = null

    fun <T : Any> open(position: Long, offline: Boolean, download: () -> T?): T? {
        if (local == false) return null
        val stream = try {
            download()
        } catch (e: IOException) {
            // An unreadable private copy should not block a fresh online play.
            if (local == true || offline || position != 0L ||
                e is InterruptedIOException || Thread.currentThread().isInterrupted) throw e
            null
        }
        if (stream == null && local == true) throw IOException("Download no longer available")
        if (stream != null || !offline) local = stream != null
        return stream
    }
}

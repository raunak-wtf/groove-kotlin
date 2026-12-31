package com.groove.music.playback

/** Confined to the controller thread. Allow one speculative request per track. */
internal class AutoplayRequests {
    class Request(var resume: Boolean)

    private var pending: Request? = null
    private var prefetched = false
    val loading get() = pending != null
    val canPrefetch get() = !prefetched && !loading

    fun begin(resume: Boolean): Request? {
        pending?.let {
            // The song ended or Next was tapped while recommendations were loading.
            if (resume) it.resume = true
            return null
        }
        if (!resume && prefetched) return null
        prefetched = true
        return Request(resume).also { pending = it }
    }

    fun current(request: Request) = pending === request

    fun finish(request: Request) {
        if (current(request)) pending = null
    }

    fun changeTrack() {
        pending = null
        prefetched = false
    }
}

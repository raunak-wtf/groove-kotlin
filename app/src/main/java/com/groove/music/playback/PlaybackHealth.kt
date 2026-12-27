package com.groove.music.playback

/** Main-thread only. Keep counters for one track in memory, with no titles, links or user IDs. */
internal class PlaybackHealth {
    private var played = false
    private var waiting = false
    private var stalls = 0
    private var underruns = 0
    private var loadErrors = 0
    private var focusInterruptions = 0
    private var atLastStall = -1L
    private var atLastUnderrun = -1L

    fun playing() { played = true }
    fun seek() { played = false }
    fun buffering(active: Boolean, positionMs: Long) {
        if (active && !waiting && played) {
            stalls++
            atLastStall = positionMs
        }
        waiting = active
    }

    fun underrun(aheadMs: Long) {
        underruns++
        atLastUnderrun = aheadMs
    }
    fun loadError() { loadErrors++ }
    fun focusLost() { focusInterruptions++ }

    fun report(source: String, aheadMs: Long) = buildString {
        appendLine("$source · ${seconds(aheadMs)} buffered")
        append("Playback stalls · $stalls")
        if (atLastStall >= 0) append(" (last at ${seconds(atLastStall)})")
        appendLine()
        append("Audio output gaps · $underruns")
        if (atLastUnderrun >= 0) append(" (${seconds(atLastUnderrun)} buffered at last gap)")
        appendLine()
        appendLine("Load errors · $loadErrors")
        append("Audio focus interruptions · $focusInterruptions")
    }

    private fun seconds(ms: Long) = "${ms.coerceAtLeast(0) / 1000}s"
}

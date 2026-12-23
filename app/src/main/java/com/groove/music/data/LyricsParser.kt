package com.groove.music.data

/** LRC / enhanced-LRC parser shared by the Android lyrics screen. */
object LyricsParser {
    data class Word(val time: Double, val text: String)

    data class Line(
        val time: Double?,
        val text: String,
        val words: List<Word> = emptyList(),
    )

    private val tag = Regex("\\[(\\d{1,2}):(\\d{1,2}(?:[.:]\\d{1,3})?)]")
    private val meta = Regex("^\\s*\\[(ti|ar|al|au|by|re|ve|length):", RegexOption.IGNORE_CASE)
    private val offsetTag = Regex("^\\s*\\[offset:\\s*([+-]?\\d+)\\s*]", RegexOption.IGNORE_CASE)
    private val wordChunk = Regex("<(\\d{1,3}):(\\d{2}(?:[.:]\\d{1,3})?)>([^<]*)")

    fun looksSynced(raw: String): Boolean = tag.containsMatchIn(raw)

    fun parse(raw: String): List<Line> {
        if (raw.isBlank()) return emptyList()
        if (!looksSynced(raw)) {
            return raw.replace(Regex("\\n{3,}"), "\n\n")
                .split("\n")
                .map { Line(null, it.trimEnd()) }
        }
        val lines = mutableListOf<Line>()
        var offsetMs = 0.0
        for (line in raw.split(Regex("\\r?\\n"))) {
            val offsetMatch = offsetTag.find(line)
            if (offsetMatch != null) {
                offsetMs = offsetMatch.groupValues[1].toDoubleOrNull() ?: 0.0
                continue
            }
            if (meta.containsMatchIn(line)) continue
            val stamps = tag.findAll(line).map { m ->
                val min = m.groupValues[1].toIntOrNull() ?: 0
                val sec = m.groupValues[2].replace(':', '.').toDoubleOrNull() ?: 0.0
                min * 60.0 + sec
            }.toList()
            if (stamps.isEmpty()) {
                val text = line.trim()
                if (text.isNotEmpty()) lines += Line(null, text)
                continue
            }
            val firstEnd = tag.findAll(line).last().range.last + 1
            val rawText = line.substring(firstEnd)
            val text = rawText.replace(Regex("<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>"), "").trim()
            val chunks = wordChunk.findAll(rawText).map { m ->
                val min = m.groupValues[1].toIntOrNull() ?: 0
                val sec = m.groupValues[2].replace(':', '.').toDoubleOrNull() ?: 0.0
                Triple(min * 60.0 + sec, m.groupValues[3], m.value)
            }.toList()
            for (stamp in stamps) {
                val words = chunks
                    .map { (time, chunk, _) -> Word(time + stamp - stamps.first(), chunk) }
                    .filter { it.text.isNotEmpty() }
                val valid = words.size > 1 &&
                    words.joinToString("") { it.text }.trim() == text &&
                    words.zipWithNext().all { (a, b) -> b.time >= a.time - 0.001 }
                lines += if (valid) Line(stamp, text, words) else Line(stamp, text)
            }
        }
        return lines
            .map { line ->
                val time = line.time?.let { maxOf(0.0, it - offsetMs / 1000.0) }
                if (line.words.isEmpty()) Line(time, line.text)
                else Line(
                    time,
                    line.text,
                    line.words.map { it.copy(time = maxOf(0.0, it.time - offsetMs / 1000.0)) },
                )
            }
            .sortedBy { it.time ?: -1.0 }
    }

    fun activeLineIndex(lines: List<Line>, positionSec: Double): Int {
        if (lines.isEmpty() || !positionSec.isFinite()) return -1
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val time = lines[mid].time
            if (time == null) {
                lo = mid + 1
                continue
            }
            if (time <= positionSec) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }
}

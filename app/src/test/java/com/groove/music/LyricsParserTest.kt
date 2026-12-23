package com.groove.music

import com.groove.music.data.LyricsParser
import com.groove.music.data.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsParserTest {
    @Test
    fun parsesTimedLinesAndActiveLineIndex() {
        val lines = LyricsParser.parse("Credits\n[00:03.25][00:20.250]A\n[00:12:00]B")
        assertTrue(LyricsParser.looksSynced("[00:01.00]x"))
        assertEquals(
            listOf(-1, -1, 1, 2, 3, 1, -1),
            listOf(0.0, 3.24, 3.25, 12.0, 20.25, 4.0, 0.0).map {
                LyricsParser.activeLineIndex(lines, it)
            },
        )
        assertFalse(LyricsParser.looksSynced("Plain text"))
        assertEquals(-1, LyricsParser.activeLineIndex(LyricsParser.parse("Plain text"), 25.0))
    }

    @Test
    fun parsesWordTimestampsAndOffsets() {
        val lines = LyricsParser.parse("[offset:+250]\n[00:01.00]<00:01.00>One <00:01.5>two")
        assertEquals(1, lines.size)
        val line = lines[0]
        assertEquals(0.75, line.time!!, 0.0001)
        assertEquals("One two", line.text)
        assertEquals(2, line.words.size)
        assertEquals(0.75, line.words[0].time, 0.0001)
        assertEquals(1.25, line.words[1].time, 0.0001)
    }

    @Test
    fun normalizesServerUrls() {
        assertEquals("https://groove.example", SettingsStore.normalizeUrl("groove.example/"))
        assertEquals("http://10.0.2.2:3000", SettingsStore.normalizeUrl("http://10.0.2.2:3000/"))
    }
}

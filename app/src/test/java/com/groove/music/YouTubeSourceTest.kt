package com.groove.music

import com.groove.music.data.YouTubeSource
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class YouTubeSourceTest {
    @Test fun supportedLinks() {
        val id = "BddP6PYo2gs"
        for (url in listOf("https://youtu.be/$id?t=20", "https://music.youtube.com/watch?v=$id&list=abc",
            "https://www.youtube.com/shorts/$id", "https://m.youtube.com/watch?v=$id")) {
            assertEquals(id, YouTubeSource.videoId(url))
        }
        assertNull(YouTubeSource.videoId("https://youtube.com.example.org/watch?v=$id"))
        assertNull(YouTubeSource.videoId("https://youtu.be/invalid"))
        assertNull(YouTubeSource.videoId("https://youtube.com/watch?v=$id%22"))
    }

    @Test fun searchResultFiltering() {
        val row = """{"videoRenderer":{"videoId":"BddP6PYo2gs","title":{"runs":[{"text":"Title"}]},"ownerText":{"simpleText":"Artist"},"lengthText":{"simpleText":"2:53"}}}"""
        val page = """<script>var ytInitialData = {"contents":{"twoColumnSearchResultsRenderer":{"primaryContents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[{},$row,$row,{"videoRenderer":{"videoId":"unsafe"}}]}}]}}}}};</script>"""
        val track = YouTubeSource.parse(page).single()
        assertEquals("Title", track.title)
        assertEquals("Artist", track.channel)
        assertEquals("2:53", track.duration)
        assertThrows(IOException::class.java) { YouTubeSource.parse("<html>unavailable</html>") }
    }
}

package com.groove.music

import com.groove.music.data.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SharedLibraryTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun mixedQueueRetainsSourceAndPosition() {
        val page = json.decodeFromString<SharedCollection>("""{
           "songs":[
             {"id":"2b131020-0a8a-4669-9130-cb34a40e6531","title":"First","audioFileId":"file","primaryArtist":{"id":"a","name":"A"}},
             {"id":"yt:owv_LKJUpIs","title":"Second","audioFileId":"owv_LKJUpIs","primaryArtist":{"id":"b","name":"B"},"durationSec":180,"liked":true}
           ],"index":1,"position":124000}""")
        val current = page.songs[page.index]
        assertEquals("owv_LKJUpIs", current.youtubeId)
        assertTrue(current.liked)
        assertEquals(124000L, page.position)
        val payload = json.encodeToString(QueueUpdate(page.songs.map { it.reference() },1,page.position,true,"queue"))
        assertFalse(payload.contains("audioFileId"))
        assertTrue(payload.contains("yt:owv_LKJUpIs"))
        assertFalse(payload.contains("First"))
    }

    @Test fun createPlaylistResponseUsesNestedObject() {
        val list = json.decodeFromString<PlaylistResponse>("""{"playlist":{"id":"one","name":"My list","songCount":0}}""")
        assertEquals("My list", list.playlist.name)
    }
}

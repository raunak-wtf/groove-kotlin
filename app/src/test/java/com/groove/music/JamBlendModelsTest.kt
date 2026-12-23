package com.groove.music

import com.groove.music.data.BlendDetailResponse
import com.groove.music.data.JamStateResponse
import com.groove.music.data.JoinCodeRequest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contract tests: the DTOs must decode the exact shapes /api/jams and /api/blends return. */
class JamBlendModelsTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    @Test fun jamStatePollDecodesSongQueueParticipantsAndMessages() {
        val payload = """
            {
              "jam":{
                "id":"j1","name":"Friday mix","code":"K7QP2M","hostId":"host-1",
                "isPlaying":true,"positionSec":42.5,"positionNow":44.9,
                "updatedAt":"2026-12-22T10:00:00.000Z","serverTime":"2026-12-22T10:00:02.400Z",
                "currentSong":{
                  "id":"s1","title":"Sunset","description":"","audioFileId":"f1",
                  "coverFileId":"c1","durationSec":212.5,"genre":"pop","plays":3,
                  "hasLyrics":true,"createdAt":"2026-01-01T00:00:00.000Z",
                  "primaryArtist":{"id":"a1","name":"Asha","avatarFileId":null,"country":"IN"},
                  "artists":[{"id":"a1","name":"Asha","avatarFileId":null,"role":"primary"}],
                  "liked":false
                },
                "queue":[
                  {"id":"q1","position":1,"votes":2,"voted":false,
                   "addedById":"u2","addedByName":"Bilal","addedAt":"2026-12-22T09:58:00.000Z",
                   "song":{"id":"s2","title":"Midnight","audioFileId":"f2","durationSec":180,
                     "primaryArtist":{"id":"a2","name":"Reza"},"liked":true}}
                ],
                "host":{"id":"host-1","name":"Asha","image":null},
                "participants":[
                  {"id":"host-1","name":"Asha","image":null,"isHost":true},
                  {"id":"u2","name":"Bilal","image":"https://img","isHost":false}
                ]
              },
              "messages":[
                {"id":"m1","userId":"u2","userName":"Bilal","userImage":null,
                 "content":"Fire track 🔥","createdAt":"2026-12-22T09:59:00.000Z"}
              ]
            }
        """.trimIndent()
        val decoded = json.decodeFromString<JamStateResponse>(payload)
        val jam = decoded.jam
        assertEquals("K7QP2M", jam.code)
        assertEquals(44.9, jam.positionNow, 0.001)
        assertEquals("Sunset", jam.currentSong?.title)
        assertEquals(212.5, jam.currentSong?.durationSec ?: 0.0, 0.001)
        assertEquals("IN", jam.currentSong?.primaryArtist?.country)
        val queueItem = jam.queue.single()
        assertEquals(2, queueItem.votes)
        assertFalse(queueItem.voted)
        assertTrue(queueItem.song.liked)
        assertEquals(1, jam.participants.count { it.isHost })
        assertEquals("Bilal", decoded.messages.single().userName)
    }

    @Test fun blendDetailDecodesTasteMatchMembersAndTracklist() {
        val payload = """
            {
              "blend":{
                "id":"b1","name":"Road trip","code":"M9XW2A","ownerId":"o1",
                "createdAt":"2026-12-01T00:00:00.000Z","tasteMatch":73,
                "members":[
                  {"id":"o1","name":"Asha","image":null,"isOwner":true},
                  {"id":"u2","name":"Bilal","image":null,"isOwner":false}
                ],
                "songs":[
                  {"id":"s1","title":"Highway","audioFileId":"f1","durationSec":200.5,
                   "genre":"rock","plays":5,"hasLyrics":false,
                   "createdAt":"2026-02-02T00:00:00.000Z",
                   "primaryArtist":{"id":"a1","name":"Reza"},
                   "artists":[],"liked":true,"addedByName":"Bilal"}
                ]
              }
            }
        """.trimIndent()
        val decoded = json.decodeFromString<BlendDetailResponse>(payload)
        val blend = decoded.blend
        assertEquals(73, blend.tasteMatch)
        assertEquals(2, blend.members.size)
        assertTrue(blend.members.first().isOwner)
        val blendSong = blend.songs.single()
        assertEquals("Bilal", blendSong.addedByName)
        assertEquals("Highway", blendSong.song.title)
        assertTrue(blendSong.song.liked)
        assertEquals("a1", blendSong.song.primaryArtist.id)
    }

    @Test fun joinCodeRequestEncodesSnakeFreeCamelJson() {
        val encoded = json.encodeToString(JoinCodeRequest("k7qp2m"))
        assertEquals("{\"code\":\"k7qp2m\"}", encoded)
    }
}

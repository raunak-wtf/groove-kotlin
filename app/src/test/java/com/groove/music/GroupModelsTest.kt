package com.groove.music

import com.groove.music.data.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class GroupModelsTest {
    @Test fun timestampsAcrossServerVersions() {
        val instant = java.time.Instant.parse("2026-12-23T11:54:19.571906Z")
        assertEquals(instant, chatInstant("2026-12-23 11:54:19.571906+00"))
        assertEquals(instant, chatInstant("2026-12-23 17:24:19.571906+05:30"))
        assertEquals(instant, chatInstant(instant.toString()))
        assertNull(chatInstant("invalid"))
        assertNull(chatInstant(""))
    }

    @Test fun readGroupAndReplaceVote() {
        val state = Json.decodeFromString<GroupState>("""{
          "title":"Club",
          "members":[{"id":"a","username":"alice","role":"owner","name":"Alice"}],
          "messages":[{"id":"m","sender":"a","name":"Alice","announcement":false,
          "content":"Tonight?","options":["Yes","No"],"votes":[0,1],"choice":1,
          "createdAt":"2026-12-23T11:00:00.000Z"}]
        }""")
        assertEquals("owner", state.members.single().role)
        val post = state.messages.single()
        assertEquals("No", post.options?.get(post.choice!!))
        val vote = GroupChange("vote", "club", post.id, choice = 0)
        assertEquals(vote, Json.decodeFromString<GroupChange>(Json.encodeToString(vote)))
        assertTrue(relevantEvent("change:club", "club"))
        assertFalse(relevantEvent("change:club", "other"))
    }
}

package com.groove.music

import com.groove.music.data.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ProfileFlowTest {
    @Test fun acceptsMinimalNewConversationResponse() {
        assertEquals("dm-id", Json.decodeFromString<ChatConversationResponse>(
            """{"conversation":{"id":"dm-id"}}""").conversation.id)
    }

    @Test fun handleRulesMatchTheServer() {
        listOf("tanu", "alice", "a1234", "alice_22", "z".repeat(32)).forEach { assertNull(chatHandleError(it)) }
        listOf("alice_", "alice__22", "admin", "official", "1name", "abc", "help", "root", "abc de", "z".repeat(33))
            .forEach { assertNotNull(chatHandleError(it)) }
    }

    @Test fun olderServerCannotFalselyReportAvailable() {
        val json = Json { ignoreUnknownKeys = true }
        assertNull(json.decodeFromString<HandleAvailability>("""{"profile":null}""").available)
        assertEquals(false, json.decodeFromString<HandleAvailability>("""{"available":false}""").available)
    }
}

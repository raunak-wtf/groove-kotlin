package com.groove.music

import com.groove.music.data.*
import org.junit.Assert.*
import org.junit.Test

class TimedChatTest {
    @Test fun temporaryTextNeverGoesToSnapshot() {
        val plain = ChatMessage("1", "dm", "a", content = "ordinary")
        val flash = plain.copy(id = "2", content = "temporary", expiresAt = "2026-01-01T00:00:00Z")
        val peer = ChatUser("b", "B")
        val page = ChatMessagesResponse(ChatConversation("dm", peer), listOf(plain, flash), typing = listOf(peer))
        assertEquals(listOf(plain), page.forCache().messages)
        assertTrue(page.forCache().typing.isEmpty())
        assertNull(plain.expiryMillis())
        assertEquals(1767225600000L, flash.expiryMillis())
        assertEquals(0L, flash.copy(expiresAt = "broken").expiryMillis())
    }
}

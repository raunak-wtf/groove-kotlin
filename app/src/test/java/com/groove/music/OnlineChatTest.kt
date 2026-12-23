package com.groove.music

import com.groove.music.data.*
import org.junit.Assert.*
import org.junit.Test

class OnlineChatTest {
    private fun message(id: Int) = ChatMessage(id.toString(), "chat", "author", createdAt = id.toString().padStart(4, '0'))

    @Test fun sendAndPollCannotProduceDuplicateRows() {
        val sent = message(2)
        val updated = sent.copy(reactions = listOf(ChatReaction("👍", 1)))
        assertEquals(listOf(message(1), updated), mergeChatMessages(listOf(sent), listOf(updated, message(1))))
    }

    @Test fun idlePollReusesMessagesAndHistoryStaysBounded() {
        val messages = (1..100).map(::message)
        assertSame(messages, mergeChatMessages(messages, emptyList()))
        assertEquals((2..101).map(::message), mergeChatMessages(messages, listOf(message(101))))
    }

    @Test fun failureBackoffIsBoundedAndResetsOnSuccess() {
        assertEquals(listOf(900L,1500L,3000L,6000L,12000L,12000L,900L),
            listOf(0,1,2,3,4,100,0).map(::chatPollDelay))
    }
}

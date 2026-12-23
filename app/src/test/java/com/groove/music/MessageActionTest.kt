package com.groove.music

import com.groove.music.data.*
import org.junit.Assert.*
import org.junit.Test

class MessageActionTest {
    private val original = ChatMessage("m", "chat", "a", content = "Before")
    private val reply = ChatMessage("r", "chat", "b", content = "Reply",
        replyToId = "m", replyTo = ChatReply("m", "a", "Alice", "Before"))

    @Test fun editUpdatesQuotes() {
        val action = MessageAction("edit", listOf("m"), content = "After")
        assertEquals("After", original.afterAction(action)?.content)
        assertEquals("After", reply.afterAction(action)?.replyTo?.content)
        assertEquals("Reply", reply.afterAction(action)?.content)
    }

    @Test fun deletionRemovesQuotes() {
        for (verb in listOf("hide", "delete")) {
            val action = MessageAction(verb, listOf("m"))
            assertNull(original.afterAction(action))
            assertNull(reply.afterAction(action)?.replyTo)
            assertEquals("m", reply.afterAction(action)?.replyToId)
        }
    }
}

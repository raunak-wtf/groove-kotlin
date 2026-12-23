package com.groove.music

import com.groove.music.data.ChatAttachment
import com.groove.music.data.ChatProfileResponse
import com.groove.music.data.ChatMessagesResponse
import com.groove.music.data.SendChatMessageRequest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatModelsTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun chatThreadParsesMessagesReactionsAndTyping() {
        val payload = """
            {
              "conversation":{"id":"07e81517-5841-4e5b-914d-23b11ef4e88e","user":{"id":"a","name":"Asha"}},
              "messages":[
                {
                  "id":"one","conversationId":"07e81517-5841-4e5b-914d-23b11ef4e88e","userId":"a",
                  "userName":"Asha","content":"Listen to this",
                  "attachment":{"fileId":"file-one","name":"Clip.mp4","mime":"video/mp4","size":2048},
                  "replyTo":{"id":"two","userId":"b","userName":"Bilal","content":"Earlier"},
                  "createdAt":"2026-12-21T06:00:00.000Z",
                  "reactions":[{"emoji":"❤️","count":2,"mine":true}]
                }
              ],
              "typing":[{"id":"b","name":"Bilal"}]
            }
        """.trimIndent()
        val decoded = json.decodeFromString<ChatMessagesResponse>(payload)
        val message = decoded.messages.single()
        assertEquals("Clip.mp4", message.attachment?.name)
        assertEquals("Earlier", message.replyTo?.content)
        assertTrue(message.reactions.single().mine)
        assertEquals("Bilal", decoded.typing.single().name)
    }

    @Test fun chatProfileAndContactParseUsernames() {
        val profile = json.decodeFromString<ChatProfileResponse>(
            """{"profile":{"username":"raunak","displayName":"Raunak Singh"}}""",
        ).profile
        assertEquals("raunak", profile?.username)
        assertEquals("Raunak Singh", profile?.displayName)
        val contact = json.decodeFromString<com.groove.music.data.ChatContactsResponse>(
            """{"contacts":[{"id":"user-one","username":"asha","name":"Asha","image":null}]}""",
        ).contacts.single()
        assertEquals("asha", contact.username)
        assertEquals("Asha", contact.name)
    }

    @Test fun sendMessageRequestKeepsNullableFieldsCompact() {
        val request = SendChatMessageRequest(
            content = "Hello",
            attachment = ChatAttachment("file-one", "Song.mp3", "audio/mpeg", 1024),
            replyToId = "07e81517-5841-4e5b-914d-23b11ef4e88e",
        )
        val encoded = json.encodeToString(request)
        assertTrue(encoded.contains("\"replyToId\""))
        val plain = json.encodeToString(SendChatMessageRequest("Hi"))
        val decoded = json.decodeFromString<SendChatMessageRequest>(plain)
        assertNull(decoded.attachment)
        assertNull(decoded.replyToId)
    }
}

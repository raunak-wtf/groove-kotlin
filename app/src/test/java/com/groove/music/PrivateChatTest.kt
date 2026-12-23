package com.groove.music

import com.groove.music.data.*
import java.io.ByteArrayOutputStream
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PrivateChatTest {
    private val code = newChatKey()
    private val key = PrivateChat(code)
    private val text = "hello 👋 नमस्ते"
    private val sent = ChatMessage("id","chat","sender", content = key.seal("chat","sender","parent",text,null), replyToId = "parent")

    @Test fun receiptsCompareInstants() {
        assertTrue(chatRead("2026-01-01T00:01:00Z","2026-01-01T01:02:00+01:00"))
        assertFalse(chatRead("2026-01-01T00:01:00Z","2026-01-01T00:00:00Z"))
        assertFalse(chatRead("",null))
    }

    @Test fun privateMessagesRoundTripWithFreshNonces() {
        assertNotEquals(sent.content, key.seal("chat","sender","parent",text,null))
        assertEquals(text, PrivateChat(code).open(sent).content)
        assertTrue(sent.displayWith(key).encrypted)
        assertFalse(sent.displayWith(null).encrypted)
        assertFalse(sent.content.contains(text))
    }

    @Test fun rejectsAlteredMessagesAndCrossConversationCopies() {
        val invalid = listOf(sent.copy(userId = "another"), sent.copy(conversationId = "other"),
            sent.copy(replyToId = null), sent.copy(content = sent.content.dropLast(3)+"AAA"),
            sent.copy(attachment = ChatAttachment("id","x","audio/mp4",20)))
        invalid.forEach { assertThrows(Exception::class.java) { key.open(it) } }
        assertThrows(Exception::class.java) { PrivateChat(newChatKey()).open(sent) }
    }

    @Test fun privateFileKeyOnlyTravelsInsideEncryptedBody() {
        val file = ChatAttachment("file","voice-note.m4a","audio/mp4",9000,newChatKey())
        val wire = key.seal("chat","sender","parent",text,file)
        assertFalse(Json.encodeToString(ChatAttachment.serializer(),file).contains(file.privateKey!!))
        assertFalse(wire.contains(file.name))
        assertEquals(file, key.open(sent.copy(content=wire, attachment=file.copy(privateKey=null))).attachment)
        assertThrows(Exception::class.java) { key.seal("chat","sender",null,text,file.copy(privateKey=null)) }
    }

    @Test fun streamVerifiesEverySegmentAndRejectsTruncation() {
        val bytes = ByteArray(2_000_000) { it.toByte() }
        val out = ByteArrayOutputStream()
        val aad = "GrooveFile1".toByteArray()
        privateStream(code).newEncryptingStream(out,aad).use { it.write(bytes) }
        fun read(b: ByteArray) = privateStream(code).newDecryptingStream(b.inputStream(),aad).use { it.readBytes() }
        val sealed = out.toByteArray()
        assertArrayEquals(bytes,read(sealed))
        assertThrows(Exception::class.java) { read(sealed.copyOf(sealed.size-1)) }
        sealed[70000] = sealed[70000].inc()
        assertThrows(Exception::class.java) { read(sealed) }
    }

    @Test fun rejectsInvalidKeyAndOversizeTextBeforeSending() {
        assertThrows(Exception::class.java) { PrivateChat("not a key") }
        assertThrows(Exception::class.java) { key.seal("chat","sender",null,"a".repeat(4000),null) }
    }
}

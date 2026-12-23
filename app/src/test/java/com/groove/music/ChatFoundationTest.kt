package com.groove.music

import com.groove.music.data.*
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.*
import org.junit.Test

class ChatFoundationTest {
    @Test fun cacheBindsSessionAndConversation() {
        val key = SecretKeySpec(ByteArray(32), "AES")
        val bytes = SnapshotCipher.seal(key, "dm/a", "session", "hello 🎧")
        assertEquals("hello 🎧", SnapshotCipher.open(key, "dm/a", "session", bytes))
        assertFalse(bytes.contentEquals(SnapshotCipher.seal(key, "dm/a", "session", "hello 🎧")))
        assertTrue(runCatching { SnapshotCipher.open(key, "dm/b", "session", bytes) }.isFailure)
        assertTrue(runCatching { SnapshotCipher.open(key, "dm/a", "new", bytes) }.isFailure)
        bytes[12] = bytes[12].inc()
        assertTrue(runCatching { SnapshotCipher.open(key, "dm/a", "session", bytes) }.isFailure)
    }

    @Test fun liveFiltering() {
        assertTrue(relevantEvent("ready", "one"))
        assertTrue(relevantEvent("typing:one", "one"))
        assertFalse(relevantEvent("typing:one", null))
        assertFalse(relevantEvent("message:two", "one"))
        assertTrue(relevantEvent("change:two", null))
    }

    @Test fun notificationAccountGuard() {
        val payload = mapOf("recipient" to "a", "kind" to "chat")
        assertTrue(acceptPush("a", payload, false))
        assertFalse(acceptPush("b", payload, false))
        assertFalse(acceptPush("a", payload, true))
        assertFalse(acceptPush("a", emptyMap(), false))
    }
}

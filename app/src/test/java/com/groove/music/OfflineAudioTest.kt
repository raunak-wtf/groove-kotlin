package com.groove.music

import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.Aead
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.groove.music.data.OfflineAudio
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineAudioTest {
    @get:Rule val folder = TemporaryFolder()
    private fun wrappingKey(): Aead {
        AeadConfig.register()
        return KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM)
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    @Test fun encryptedCacheSupportsRestartAndRandomAccess() {
        val master = wrappingKey()
        val keys = File(folder.root, "keys")
        val file = folder.newFile()
        val bytes = ByteArray(1_057_057) { (it % 251).toByte() }
        OfflineAudio(keys) { master }.write(file, "track") { it.write(bytes) }
        assertFalse(file.readBytes().take(64) == bytes.take(64))
        OfflineAudio(keys) { master }.open(file, "track").use { channel ->
            assertEquals(bytes.size.toLong(), channel.size())
            for (start in listOf(0, 4090, 930000, 123, bytes.size - 1)) {
                channel.position(start.toLong())
                val end = minOf(bytes.size, start + 65000)
                val buf = ByteBuffer.allocate(end - start)
                while (buf.hasRemaining()) assertTrue(channel.read(buf) > 0)
                assertArrayEquals(bytes.copyOfRange(start, end), buf.array())
            }
            assertEquals(-1, channel.read(ByteBuffer.allocate(1)))
        }
    }

    @Test fun cachedAudioIsBoundToItsTrackAndInstall() {
        val key = wrappingKey()
        val file = folder.newFile()
        val keys = File(folder.root, "keys")
        val store = OfflineAudio(keys) { key }
        store.write(file, "a") { it.write(ByteArray(9000)) }
        fun read(source: OfflineAudio, id: String) = source.open(file, id).use { it.read(ByteBuffer.allocate(100)) }
        assertEquals(100, read(store, "a"))
        assertThrows(java.io.IOException::class.java) { read(store, "b") }
        val other = wrappingKey()
        assertThrows(java.io.IOException::class.java) { read(OfflineAudio(keys) { other }, "a") }
    }

    @Test fun readsDownloadsCreatedByGroove018WithTink118() {
        fun sample(name: String) = folder.newFile(name).apply {
            writeBytes(requireNotNull(OfflineAudioTest::class.java.classLoader?.getResourceAsStream("tink118/$name")).use { it.readBytes() })
        }
        // Fixed key only for this synthetic, non-user fixture.
        val store = OfflineAudio(sample("wrapped.bin")) { com.google.crypto.tink.subtle.AesGcmJce(ByteArray(32)) }
        store.open(sample("track.bin"), "fixture").use {
            it.position(4030)
            val out = ByteBuffer.allocate(4800)
            while (out.hasRemaining()) assertTrue(it.read(out) > 0)
            assertArrayEquals(ByteArray(4800) { i -> ((4030 + i) % 251).toByte() }, out.array())
        }
    }
}

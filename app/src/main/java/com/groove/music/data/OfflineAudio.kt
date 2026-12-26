package com.groove.music.data

import com.google.crypto.tink.Aead
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.integration.android.AndroidKeystoreKmsClient
import com.google.crypto.tink.streamingaead.PredefinedStreamingAeadParameters
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import java.io.File
import java.io.IOException
import java.nio.channels.SeekableByteChannel

/** The wrapped keyset survives cache clears. No unwrapped key is written to disk. */
internal class OfflineAudio(private val keyFile: File, private val master: () -> Aead = {
    AndroidKeystoreKmsClient.getOrGenerateNewAeadKey("android-keystore://groove_offline_v1")
}) {
    private val cipher: StreamingAead by lazy {
        StreamingAeadConfig.register()
        val wrappingKey = master()
        val keys = if (keyFile.exists()) {
            TinkProtoKeysetFormat.parseEncryptedKeyset(keyFile.readBytes(), wrappingKey, byteArrayOf())
        } else {
            val handle = KeysetHandle.generateNew(PredefinedStreamingAeadParameters.AES256_GCM_HKDF_4KB)
            val temp = File(keyFile.parentFile, keyFile.name + ".tmp")
            temp.writeBytes(TinkProtoKeysetFormat.serializeEncryptedKeyset(handle, wrappingKey, byteArrayOf()))
            if (!temp.renameTo(keyFile)) throw IOException("Cannot store offline key")
            handle
        }
        keys.getPrimitive(RegistryConfiguration.get(), StreamingAead::class.java)
    }

    inline fun write(file: File, id: String, copy: (java.io.OutputStream) -> Unit) {
        file.outputStream().buffered(65536).use { out ->
            cipher.newEncryptingStream(out, id.toByteArray()).use(copy)
        }
    }

    fun open(file: File, id: String): SeekableByteChannel {
        val channel = file.inputStream().channel
        try {
            return cipher.newSeekableDecryptingChannel(channel, id.toByteArray()).apply {
                // Tink must authenticate the first segment before Media3 can query size.
                if (read(java.nio.ByteBuffer.allocate(1)) != 1) throw IOException("Empty offline audio")
                position(0L)
            }
        } catch (e: Exception) {
            channel.close()
            throw IOException("Cannot open offline audio", e)
        }
    }
}

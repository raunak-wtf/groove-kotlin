package com.groove.music.data

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Device-only metadata cache. A later login cannot read an earlier session's library. */
internal class LibraryCache(context: Context, private val key: () -> SecretKey, folder: String = "account-shelves") {
    private val dir = File(context.cacheDir, folder)
    private fun file(path: String): AtomicFile {
        val id = MessageDigest.getInstance("SHA-256").digest(path.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return AtomicFile(File(dir, id))
    }

    @Synchronized fun remove(path: String) = file(path).delete()

    @Synchronized fun save(path: String, session: String, content: String) {
        if (content.length > 500_000) return
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            require(cipher.iv.size == 12)
            cipher.updateAAD((path + "\n" + session).toByteArray())
            val encrypted = cipher.doFinal(content.toByteArray())
            dir.mkdirs()
            val cache = file(path)
            val stream = cache.startWrite()
            try {
                stream.write(cipher.iv)
                stream.write(encrypted)
                cache.finishWrite(stream)
            } catch (e: Exception) {
                cache.failWrite(stream)
                throw e
            }
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(16)?.forEach { it.delete() }
        }
    }

    @Synchronized fun read(path: String, session: String): String? = runCatching {
        val bytes = file(path).readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD((path + "\n" + session).toByteArray())
        String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }.getOrNull()
}

package com.groove.music.data

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request

/** Persist only encrypted attachments. The caller owns the temporary viewer file. */
internal class ChatMediaCache(private val root: File, private val client: OkHttpClient) {
    private val directory = File(root, "private-media")
    private val maxFile = 50L * 1024 * 1024

    suspend fun open(owner: String, url: String, attachment: ChatAttachment, target: File) {
        val stream = privateStream(requireNotNull(attachment.privateKey))
        require(attachment.size in 1..maxFile)
        directory.mkdirs()
        val id = MessageDigest.getInstance("SHA-256").digest("$owner\n$url".toByteArray())
            .joinToString("") { "%02x".format(it) }
        val cached = File(directory, id)
        if (!cached.isFile) {
            val temp = File.createTempFile("media-", ".part", directory)
            try {
                client.newCall(Request.Builder().url(url).build()).execute().use { result ->
                    check(result.isSuccessful)
                    temp.outputStream().use { copyLimited(result.body.byteStream(), it, maxFile) }
                }
                check(temp.renameTo(cached) || cached.isFile)
            } finally { temp.delete() }
        }
        try {
            cached.inputStream().use { source ->
                stream.newDecryptingStream(source, "GrooveFile1".toByteArray()).use { input ->
                    target.outputStream().use { check(copyLimited(input, it, attachment.size) == attachment.size) }
                }
            }
        } catch (e: java.io.IOException) {
            cached.delete()
            throw e
        }
        cached.setLastModified(System.currentTimeMillis())
        var size = 0L
        directory.listFiles()?.filterNot { it.name.endsWith(".part") }?.sortedByDescending { it.lastModified() }
            ?.forEach { size += it.length(); if (size > 96L * 1024 * 1024) it.delete() }
    }

    private suspend fun copyLimited(input: InputStream, output: OutputStream, limit: Long): Long {
        val buffer = ByteArray(65536)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n == -1) return total
            total += n
            if (total > limit) throw java.io.IOException("Invalid file size")
            output.write(buffer, 0, n)
        }
    }
}

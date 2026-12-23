package com.groove.music.data

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val PRIVATE_PREFIX = "GroovePrivate1."
internal fun newChatKey() = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
internal fun chatKey(code: String): ByteArray {
    val bytes = Base64.getUrlDecoder().decode(code)
    require(bytes.size == 32 && Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) == code)
    return bytes
}

@Serializable
internal data class PrivateBody(val text: String, val file: ChatAttachment? = null, val fileKey: String? = null)

internal fun privateStream(key: String) = AesGcmHkdfStreaming(chatKey(key), "HmacSha256", 32, 65536, 0)

internal class PrivateChat(code: String) {
    private val key = SecretKeySpec(chatKey(code), "AES")
    private fun context(chat: String, sender: String, reply: String?) =
        "groove/dm/1\n$chat\n$sender\n${reply.orEmpty()}".toByteArray()

    fun seal(chat: String, sender: String, reply: String?, text: String, file: ChatAttachment?): String {
        require(file == null || file.privateKey != null) { "Attach the file again to encrypt it" }
        val body = Json.encodeToString(PrivateBody.serializer(), PrivateBody(text, file, file?.privateKey))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(context(chat, sender, reply))
        val wire = PRIVATE_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(cipher.iv + cipher.doFinal(body.toByteArray()))
        require(wire.length <= 4000) { "Private message too long. Split it into shorter messages." }
        return wire
    }

    fun open(message: ChatMessage): ChatMessage {
        val bytes = Base64.getUrlDecoder().decode(message.content.removePrefix(PRIVATE_PREFIX))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(context(message.conversationId, message.userId, message.replyToId))
        val body = Json.decodeFromString(PrivateBody.serializer(), String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
        require(body.file?.fileId == message.attachment?.fileId)
        if (body.file != null) chatKey(requireNotNull(body.fileKey))
        return message.copy(content = body.text, attachment = body.file?.copy(privateKey = body.fileKey), encrypted = true)
    }
}

internal fun ChatMessage.displayWith(key: PrivateChat?): ChatMessage {
    val safe = if (replyTo?.content?.startsWith(PRIVATE_PREFIX) == true)
        copy(replyTo = replyTo.copy(content = "Private message")) else this
    if (!content.startsWith(PRIVATE_PREFIX)) return safe
    return runCatching { key?.open(safe) }.getOrNull()
        ?: safe.copy(content = if (key == null) "Private message · Enter your chat key" else "Couldn’t authenticate private message", attachment = null)
}

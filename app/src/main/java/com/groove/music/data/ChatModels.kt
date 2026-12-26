package com.groove.music.data

import kotlinx.serialization.Serializable

@Serializable
data class ChatUser(
    val id: String,
    val name: String,
    val username: String? = null,
    val image: String? = null,
    val online: Boolean = false,
    val lastSeen: String? = null,
)

@Serializable
data class ChatContact(
    val id: String,
    val username: String,
    val name: String,
    val image: String? = null,
)

@Serializable
data class ChatAttachment(
    val fileId: String,
    val name: String,
    val mime: String,
    val size: Long = 0L,
    @kotlinx.serialization.Transient val privateKey: String? = null,
)

@Serializable
data class ChatReply(
    val id: String,
    val userId: String,
    val userName: String,
    val content: String = "",
)

@Serializable
data class ChatReaction(
    val emoji: String,
    val count: Int = 0,
    val mine: Boolean = false,
)

@Serializable
data class ChatMessage(
    val id: String,
    val conversationId: String,
    val userId: String,
    val userName: String = "",
    val userImage: String? = null,
    val content: String = "",
    val attachment: ChatAttachment? = null,
    val replyToId: String? = null,
    val replyTo: ChatReply? = null,
    val createdAt: String = "",
    @kotlinx.serialization.Transient val encrypted: Boolean = false,
    val reactions: List<ChatReaction> = emptyList(),
    val editedAt: String? = null,
    val forwarded: Boolean = false,
    val pinned: Boolean = false,
    val saved: Boolean = false,
    val expiresAt: String? = null,
    val lifetime: Int = 0,
)

@Serializable
data class ChatConversation(
    val id: String,
    val user: ChatUser,
    val lastMessage: ChatMessage? = null,
    val unread: Int = 0,
    val updatedAt: String = "",
)

@Serializable
data class ChatProfile(
    val username: String = "",
    val displayName: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class ChatProfileResponse(
    val profile: ChatProfile? = null,
    val user: ProfileIdentity? = null,
)

@Serializable
data class ProfileIdentity(
    val id: String,
    val name: String,
    val image: String? = null,
)

@Serializable
data class ChatContactsResponse(
    val contacts: List<ChatContact> = emptyList(),
)

@Serializable
data class ChatConversationsResponse(
    val conversations: List<ChatConversation> = emptyList(),
)

@Serializable
data class ChatConversationResponse(
    val conversation: ChatOpened,
)

@Serializable
data class ChatMessagesResponse(
    val conversation: ChatConversation,
    val messages: List<ChatMessage> = emptyList(),
    val cursor: String? = null,
    val peerReadAt: String? = null,
    val typing: List<ChatUser> = emptyList(),
)

@Serializable
data class ChatMessageResponse(
    val message: ChatMessage,
)

@Serializable
data class ChatUploadResponse(
    val attachment: ChatAttachment,
    val warning: String? = null,
)

@Serializable
data class ChatReactionResponse(
    val removed: Boolean = false,
    val reactions: List<ChatReaction> = emptyList(),
)

@Serializable
data class ChatActionResponse(
    val read: Boolean = false,
    val typing: Boolean = false,
    val deleted: Boolean = false,
)

// An outgoing POST and the next poll may both report the same message.
internal fun mergeChatMessages(previous: List<ChatMessage>, updates: List<ChatMessage>): List<ChatMessage> {
    if (updates.isEmpty()) return previous
    val byId = previous.associateByTo(linkedMapOf()) { it.id }
    updates.forEach { byId[it.id] = it }
    return byId.values.sortedBy { it.createdAt }.takeLast(100)
}

internal fun chatPollDelay(failures: Int): Long =
    if (failures <= 0) 900L else 1500L shl (failures - 1).coerceAtMost(3)

internal fun chatRead(createdAt: String, readAt: String?): Boolean =
    readAt != null && chatInstant(createdAt)?.let { created -> chatInstant(readAt)?.let { !created.isAfter(it) } } == true

@Serializable
data class ChatOpened(val id: String)

@Serializable
internal data class HandleAvailability(val available: Boolean? = null)

private val handlePattern = Regex("[a-z][a-z0-9_]{2,30}[a-z0-9]")
private val reservedHandles = setOf("admin","administrator","groove","help","official","root","staff","support","system")
internal fun chatHandleError(handle: String): String? = when {
    handle.length !in 4..32 -> "Use 4–32 letters, numbers or underscores."
    !handlePattern.matches(handle) -> "Start with a letter, use a–z, 0–9 or _, and end with a letter or number."
    "__" in handle -> "Use one underscore at a time."
    handle in reservedHandles -> "This username is reserved."
    else -> null
}

@Serializable
internal data class MessageAction(
    val action: String,
    val ids: List<String>,
    val target: String? = null,
    val content: String? = null,
)

internal fun ChatMessage.afterAction(request: MessageAction): ChatMessage? {
    val affected = id in request.ids
    val quoted = replyToId in request.ids
    return when (request.action) {
        "save", "unsave" -> if (affected) copy(saved = request.action == "save") else this
        "pin", "unpin" -> if (affected) copy(pinned = request.action == "pin") else this
        "edit" -> copy(
            content = if (affected) request.content.orEmpty() else content,
            editedAt = if (affected) "edited" else editedAt,
            replyTo = if (quoted) replyTo?.copy(content = request.content.orEmpty()) else replyTo,
        )
        "hide", "delete" -> when {
            affected -> null
            quoted -> copy(replyTo = null)
            else -> this
        }
        else -> this
    }
}

@Serializable
internal data class ChatMarks(val messages: List<ChatMessage>)

@Serializable
internal data class TimedRequest(val content: String, val sendAt: Long?, val lifetime: Int)

internal fun ChatMessage.expiryMillis(): Long? = expiresAt?.let {
    runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrDefault(0L)
}

internal fun ChatMessagesResponse.forCache() = copy(
    messages = messages.filter { it.expiresAt == null },
    typing = emptyList(),
)

// Older servers returned PostgreSQL timestamps with a space and a short offset.
internal fun chatInstant(value: String): java.time.Instant? = runCatching {
    val normalized = if (value.getOrNull(10) == ' ') {
        val iso = value.replaceFirst(' ', 'T')
        if (iso.getOrNull(iso.length - 3) in listOf('+', '-')) iso + ":00" else iso
    } else value
    java.time.OffsetDateTime.parse(normalized).toInstant()
}.getOrNull()

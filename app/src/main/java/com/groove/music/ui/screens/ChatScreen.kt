package com.groove.music.ui.screens
import androidx.compose.material.icons.rounded.SportsEsports
import com.groove.music.ui.LocalGames
import com.groove.music.data.GameLink
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.runtime.saveable.rememberSaveable

import com.groove.music.data.*
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.runtime.key
import kotlinx.coroutines.flow.distinctUntilChanged
import com.groove.music.data.watchChat
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.groove.music.data.mergeChatMessages
import com.groove.music.data.chatPollDelay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.conflate
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.groove.music.data.ChatAttachment
import com.groove.music.data.ChatContact
import com.groove.music.data.ChatConversation
import com.groove.music.data.ChatMessage
import com.groove.music.data.ChatMessagesResponse
import com.groove.music.data.ChatProfile
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.EmptyState
import com.groove.music.ui.components.GrooveArtwork
import com.groove.music.ui.components.GrooveLoading
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val reactionChoices = listOf("❤️", "😂", "😮", "😢", "👍", "🔥", "🎵")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(onOpenConversation: (String) -> Unit) {
    val account by LocalGrooveContainer.current.session.session.collectAsState()
    key(account?.user?.id) { ChatInbox(onOpenConversation) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatInbox(onOpenConversation: (String) -> Unit) {
    val container = LocalGrooveContainer.current
    val session by container.session.session.collectAsState()
    val scope = rememberCoroutineScope()
    var groups by rememberSaveable { mutableStateOf(false) }
    if (groups) {
        GroupChats(session?.user?.id ?: return) { groups = false }
        return
    }
    var profile by remember { mutableStateOf<ChatProfile?>(null) }
    var profileLoaded by remember { mutableStateOf(false) }
    var conversations by remember { mutableStateOf<List<ChatConversation>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<ChatConversation?>(null) }
    var suggestedHandle by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<ChatContact>?>(null) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var opening by remember { mutableStateOf(false) }


    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val cache = container.session.chatCache
    val owner = session?.user?.id ?: return
    val token = session?.token ?: return
    val inbox = "inbox/$owner"
    var showSaved by remember { mutableStateOf(false) }
    if (showSaved) MessageMarks(owner, open = onOpenConversation) { showSaved = false }
    val pins = LocalContext.current.getSharedPreferences("chat-pins", 0)
    var pinned by remember(owner) { mutableStateOf(pins.getStringSet(owner, emptySet()).orEmpty().toSet()) }
    suspend fun rememberProfile(value: ChatProfile?) = withContext(Dispatchers.IO) {
        if (value == null) cache.remove("profile/$owner")
        else cache.save("profile/$owner", token, container.json.encodeToString(ChatProfile.serializer(), value))
    }
    val inboxLock = remember { Mutex() }
    suspend fun load() = inboxLock.withLock {
        runCatching { container.api.chatConversations() }
            .onSuccess {
                if (conversations != it) {
                    conversations = it
                    withContext(Dispatchers.IO) {
                        cache.save(inbox, token, container.json.encodeToString(ChatConversationsResponse.serializer(), ChatConversationsResponse(it)))
                    }
                }
                error = null
            }
            .onFailure {
                if (it is CancellationException) throw it
                if (it is ApiException && it.status in listOf(401, 403, 404)) {
                    conversations = null
                    withContext(Dispatchers.IO) { cache.remove(inbox) }
                }
                error = it.message ?: "Couldn’t load chats"
            }
        Unit
    }

    suspend fun loadProfile() {
        runCatching { container.api.chatProfile() }
            .onSuccess {
                profile = it
                profileLoaded = true
                rememberProfile(it)
                error = null
            }
            .onFailure { error = it.message ?: "Couldn’t load your chat profile" }
    }

    suspend fun search() {
        val query = searchQuery.trim()
        if (query.isEmpty()) {
            searchResults = null
            searchError = null
            return
        }
        if (query.trimStart('@').isEmpty()) {
            searchResults = emptyList()
            return
        }
        runCatching { container.api.chatContacts(query) }
            .onSuccess {
                if (searchQuery.trim() != query) return
                searchResults = it
                searchError = null
            }
            .onFailure {
                if (it is CancellationException) throw it
                if (searchQuery.trim() != query) return
                searchResults = emptyList()
                searchError = it.message ?: "Couldn’t search usernames"
            }
    }

    LaunchedEffect(owner) {
        profile = withContext(Dispatchers.IO) {
            cache.read("profile/$owner", token)?.let { runCatching { container.json.decodeFromString(ChatProfile.serializer(), it) }.getOrNull() }
        }
        withContext(Dispatchers.IO) {
            cache.read(inbox, token)?.let { runCatching { container.json.decodeFromString(ChatConversationsResponse.serializer(), it) }.getOrNull() }
        }?.let { conversations = it.conversations.map { c -> c.copy(user = c.user.copy(online = false)) } }
        if (profile != null) {
            kotlinx.coroutines.coroutineScope {
                launch { loadProfile() }
                launch { load() }
            }
        } else {
            loadProfile()
            if (profile != null) load()
        }
        loading = false
    }

    LaunchedEffect(lifecycle, profile, loading, searchQuery.isBlank()) {
        if (loading || profile == null || searchQuery.isNotBlank()) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            container.api.watchChat(null, { if (it == 0) 5000L else 12000L }) {
                load()
                error == null
            }
        }
    }

    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            searchResults = null
            searchError = null
            return@LaunchedEffect
        }
        searchResults = null
        searchError = null
        delay(250)
        search()
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Chats",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            if (profile != null && !editing) IconButton(onClick = { showSaved = true }) {
                Icon(Icons.Rounded.Bookmark, "Saved messages")
            }
            profile?.let { current ->
                if (!editing) TextButton(onClick = { editing = true }, enabled = profileLoaded || !loading,
                    modifier = Modifier.widthIn(max = 190.dp)) {
                    Text("@${current.username}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Rounded.Edit, "Edit chat profile", Modifier.size(18.dp))
                }
            }
        }

        if (profile != null && !editing) OutlinedButton(
            onClick = { groups = true }, modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)
        ) { Text("Groups & invitations") }

        if ((profileLoaded && profile == null) || editing) {
            ChatProfileEditor(profile, session?.user ?: return, suggestedHandle = suggestedHandle, onSaved = { saved ->
                profile = saved
                profileLoaded = true
                editing = false
                suggestedHandle = null
                searchQuery = ""
                error = null
                scope.launch {
                    rememberProfile(saved)
                    load()
                }
            }, cancel = { editing = false; suggestedHandle = null })
        } else if (profile == null) {
            if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { GrooveLoading(Modifier.size(36.dp)) }
            else ChatErrorState(error ?: "Couldn’t load profile") {
                scope.launch { loadProfile(); if (profile != null) load() }
            }
        } else {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(80) },
                placeholder = { Text("Search name or @username") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    refreshing = true
                    scope.launch {
                        if (searchQuery.isBlank()) {
                            loadProfile()
                            load()
                        } else {
                            search()
                        }
                        refreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    searchQuery.isNotBlank() -> {
                        val results = searchResults
                        when {
                            searchError != null -> ChatErrorState(searchError ?: "Couldn’t search usernames") {
                                scope.launch { search() }
                            }
                            results == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                GrooveLoading(Modifier.size(32.dp))
                            }
                            results.isEmpty() -> {
                                val handle = searchQuery.trim().trimStart('@').trim().lowercase()
                                val own = handle == profile?.username
                                LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                                    item {
                                        EmptyState(
                                            title = if (own) "That’s your username" else "No matching chat profile",
                                            subtitle = if (own) "Search for someone else to start a chat."
                                                else "Check the spelling or ask your friend to set a username in Groove Settings.",
                                            icon = Icons.Rounded.Search,
                                        )
                                    }
                                    if (!own && com.groove.music.data.chatHandleError(handle) == null) item {
                                        TextButton(onClick = {
                                            suggestedHandle = handle
                                            editing = true
                                        }) { Text("Check @$handle for my profile") }
                                    }
                                }
                            }
                            else -> LazyColumn(
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(results, key = { it.id }) { contact ->
                                    ContactRow(
                                        contact = contact,
                                        enabled = !opening,
                                        onClick = {
                                            if (opening) return@ContactRow
                                            opening = true
                                            scope.launch {
                                                runCatching { container.api.startChat(contact.id) }
                                                    .onSuccess {
                                                        searchQuery = ""
                                                        onOpenConversation(it)
                                                    }
                                                    .onFailure { searchError = it.message ?: "Couldn’t open chat" }
                                                opening = false
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    loading && conversations == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        GrooveLoading(Modifier.size(42.dp))
                    }
                    conversations == null -> ChatErrorState(error ?: "Couldn’t load chats") {
                        scope.launch {
                            loadProfile()
                            if (profile != null) load()
                        }
                    }
                    else -> {
                        val list = remember(conversations, pinned) { conversations.orEmpty().sortedByDescending { it.id in pinned } }
                        if (list.isEmpty()) {
                            EmptyState(
                                title = "No chats yet",
                                subtitle = "Search a @username above and start a direct message.",
                                icon = Icons.AutoMirrored.Rounded.Send,
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                items(list, key = { it.id }) { conversation ->
                                    ConversationRow(
                                        conversation = conversation,
                                        pinned = conversation.id in pinned,
                                        onPin = {
                                            pinned = if (conversation.id in pinned) pinned - conversation.id else pinned + conversation.id
                                            pins.edit().putStringSet(owner, pinned).apply()
                                        },
                                        onClick = { onOpenConversation(conversation.id) },
                                        onLongClick = { deleteTarget = conversation },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete chat?") },
            text = { Text("This chat will disappear from your list. The other person keeps their copy.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        runCatching { container.api.deleteChatConversation(target.id) }
                            .onSuccess {
                                conversations = conversations.orEmpty().filterNot { it.id == target.id }
                                deleteTarget = null
                                withContext(Dispatchers.IO) {
                                    cache.remove(inbox)
                                    cache.remove("dm/$owner/${target.id}")
                                    cache.remove("draft/$owner/${target.id}")
                                }
                            }
                            .onFailure { error = it.message ?: "Couldn’t delete chat" }
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ChatErrorState(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onRetry) { Text("Try again") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conversation: ChatConversation,
    pinned: Boolean,
    onPin: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GrooveArtwork(
                fileId = conversation.user.image,
                modifier = Modifier.size(52.dp),
                shape = CircleShape,
                contentDescription = conversation.user.name,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        conversation.user.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    conversation.user.username?.let {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "@$it",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (conversation.user.online) Text("● Online", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary)
                val last = conversation.lastMessage
                Text(
                    when {
                        last == null -> "Say hello"
                        last.content.startsWith(PRIVATE_PREFIX) -> "🔒 Private message"
                        last.content.isNotBlank() -> last.content
                        last.attachment != null -> attachmentLabel(last.attachment)
                        else -> "Message"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onPin) {
                Icon(Icons.Rounded.PushPin, if (pinned) "Unpin chat" else "Pin chat", Modifier.size(18.dp),
                    tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    conversation.lastMessage?.createdAt?.let(::chatTime).orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (conversation.unread > 0) {
                    Spacer(Modifier.height(4.dp))
                    Badge { Text(conversation.unread.coerceAtMost(99).toString()) }
                }
            }
        }
    }
}

@Composable
private fun ContactRow(contact: ChatContact, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GrooveArtwork(
                fileId = contact.image,
                modifier = Modifier.size(44.dp),
                shape = CircleShape,
                contentDescription = contact.name,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("@${contact.username}", style = MaterialTheme.typography.titleSmall)
                Text(
                    contact.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.Send, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(conversationId: String, onBack: () -> Unit) {
    val container = LocalGrooveContainer.current
    val session by container.session.session.collectAsState()
    key(conversationId, session?.user?.id) { ChatThread(conversationId, onBack) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatThread(conversationId: String, onBack: () -> Unit) {
    val container = LocalGrooveContainer.current
    val api = container.api
    val session by container.session.session.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var data by remember { mutableStateOf<ChatMessagesResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<ChatMessage?>(null) }
    var attachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<ChatMessage?>(null) }
    var viewer by remember { mutableStateOf<ChatAttachment?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var lastCursor by remember { mutableStateOf<String?>(null) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val refreshLock = remember(conversationId) { Mutex() }
    var revision by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var reconnecting by remember { mutableStateOf(false) }
    var readThrough by remember { mutableStateOf<String?>(null) }

    val owner = session?.user?.id ?: return
    val token = session?.token ?: return
    val identity = "$owner/$conversationId"
    var showTiming by remember(identity) { mutableStateOf(false) }
    var showPins by remember(identity) { mutableStateOf(false) }
    var picked by remember(identity) { mutableStateOf(emptySet<String>()) }
    var action by remember(identity) { mutableStateOf<String?>(null) }
    fun toggle(id: String) {
        picked = when {
            id in picked -> picked - id
            picked.size < 50 -> picked + id
            else -> { error = "Select up to 50 messages"; picked }
        }
    }
    androidx.activity.compose.BackHandler(picked.isNotEmpty()) { picked = emptySet() }
    val cache = container.session.chatCache
    var code by remember(identity) { mutableStateOf<String?>(null) }
    var initialized by remember(identity) { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    val secret = remember(code) { code?.let(::PrivateChat) }
    var older by remember(identity) { mutableStateOf(emptyList<ChatMessage>()) }
    val chosen = remember(older, data?.messages, picked) {
        (older + data?.messages.orEmpty()).filter { it.id in picked }.distinctBy { it.id }
    }
    val privateSample = remember(data?.messages, older) {
        data?.messages?.lastOrNull { it.content.startsWith(PRIVATE_PREFIX) }
            ?: older.lastOrNull { it.content.startsWith(PRIVATE_PREFIX) }
    }
    val privateHistory = privateSample != null
    val canCompose = initialized && (secret != null || !privateHistory) && data != null
    var loadingOlder by remember { mutableStateOf(false) }
    var reachedStart by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ChatMessage?>(null) }
    LaunchedEffect(identity) {
        try {
            code = withContext(Dispatchers.IO) { container.session.privateCode(identity) }
            initialized = true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Chat key unavailable. Restore it using the lock." }
        val snapshot = withContext(Dispatchers.IO) {
            cache.read("dm/$identity", token)?.let {
                runCatching { container.json.decodeFromString(ChatMessagesResponse.serializer(), it) }.getOrNull()
            }
        }
        if (data == null && snapshot != null) data = snapshot.copy(conversation = snapshot.conversation.copy(user = snapshot.conversation.user.copy(online = false)))
        val draft = withContext(Dispatchers.IO) { cache.read("draft/$identity", token) }
        if (text.isEmpty() && draft != null) text = draft
    }
    LaunchedEffect(data?.messages, identity) {
        val snapshot = data ?: return@LaunchedEffect
        delay(150)
        withContext(Dispatchers.IO) {
            cache.save("dm/$identity", token, container.json.encodeToString(ChatMessagesResponse.serializer(), snapshot.forCache()))
        }
    }
    LaunchedEffect(text, identity) {
        if (text.isEmpty()) return@LaunchedEffect
        delay(300)
        withContext(Dispatchers.IO) { cache.save("draft/$identity", token, text) }
    }

    var typingEpoch by remember(conversationId) { mutableStateOf(0L) }
    LaunchedEffect(typingEpoch) {
        if (typingEpoch > 0) {
            delay(4200)
            data = data?.copy(typing = emptyList())
        }
    }

    suspend fun refresh(full: Boolean = false): Boolean = refreshLock.withLock {
        val before = revision
        val after = if (full) null else lastCursor
        try {
            val fresh = api.chatMessages(conversationId, after)
            if (revision != before || sending) return@withLock false
            val messages = if (after == null) fresh.messages
                else mergeChatMessages(data?.messages.orEmpty(), fresh.messages)
            val previous = data?.messages.orEmpty()
            if (older.isNotEmpty() && previous.isNotEmpty() && messages.isNotEmpty()) {
                val boundary = previous.indexOfFirst { it.id == messages.first().id }
                if (boundary > 0) older = older + previous.take(boundary)
            }
            data = fresh.copy(messages = messages)
            if (fresh.typing.isNotEmpty()) typingEpoch++
            lastCursor = fresh.cursor
            reconnecting = false
            val incoming = messages.lastOrNull { it.userId != owner }?.id
            if (incoming != null && incoming != readThrough &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                try {
                    api.markChatRead(conversationId, incoming)
                } catch (e: ApiException) {
                    // A message can expire between fetching it and sending its receipt.
                    // Reconcile the page before treating a missing marker as a lost chat.
                    if (e.status == 404) return@withLock false
                    throw e
                }
                readThrough = incoming
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reconnecting = true
            if (e is ApiException && e.status in listOf(401, 403, 404)) {
                data = null
                older = emptyList()
                viewer = null
                withContext(Dispatchers.IO) { cache.remove("dm/$identity") }
            }
            if (data == null) error = e.message ?: "Couldn’t load this chat"
            false
        } finally {
            loading = false
        }
    }

    LaunchedEffect(conversationId, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            api.watchChat(conversationId, { chatPollDelay(it) }) { refresh(full = it) }
        }
    }

    LaunchedEffect(data?.messages?.lastOrNull()?.id, pending, finding) {
        if (finding) return@LaunchedEffect
        if (pending != null) { listState.scrollToItem(older.size + (data?.messages?.size ?: 0)); return@LaunchedEffect }
        val messages = older + data?.messages.orEmpty()
        if (messages.isEmpty()) return@LaunchedEffect
        val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
        if (last == null) listState.scrollToItem(messages.lastIndex)
        else if (last >= messages.lastIndex - 2 || messages.last().userId == session?.user?.id)
            listState.animateScrollToItem(messages.lastIndex)
    }

    LaunchedEffect(conversationId, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous = text
            snapshotFlow { text }.conflate().collect { draft ->
                if (draft != previous && draft.isNotBlank() && !sending) {
                    runCatching { api.sendChatTyping(conversationId) }
                    delay(2000)
                }
                previous = draft
            }
        }
    }

    fun upload(get: () -> Pair<File, String>) {
        uploading = true
        val privateMode = secret != null
        scope.launch {
            try {
                attachment = withContext(Dispatchers.IO) {
                    val (file, mime) = get()
                    uploadChatFile(api, file, mime, privateMode)
                }
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Couldn’t attach file" }
            finally { uploading = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && canCompose) upload { copyChatUpload(context, uri) ?: error("Unable to open file") }
    }
    var sharingMusic by remember(identity) { mutableStateOf(false) }
    if (sharingMusic && canCompose) ChatMusicSheet({ sharingMusic = false }) { invite ->
        val wire = secret?.seal(conversationId, owner, null, invite, null) ?: invite
        val sent = api.sendChatMessage(conversationId, wire)
        revision++
        data = data?.let { it.copy(messages = mergeChatMessages(it.messages, listOf(sent))) }
    }
    if (picking) ModalBottomSheet(onDismissRequest = { picking = false }) {
        val games = LocalGames.current
        if (canCompose) OptionRow(Icons.Rounded.SportsEsports, "Start a game") {
            picking = false
            games.show(chat = com.groove.music.ui.GameTarget(conversationId, data?.conversation?.user?.name ?: "chat"))
        }
        OptionRow(Icons.Rounded.QueueMusic, "Start or share a Jam or Blend") {
            picking = false
            sharingMusic = true
        }
        listOf(Triple("Photo", "image/*", Icons.Rounded.PhotoLibrary),
            Triple("Video", "video/*", Icons.Rounded.Videocam),
            Triple("File", "*/*", Icons.Rounded.AttachFile)).forEach { (label, type, icon) ->
            OptionRow(icon, label) { picking = false; picker.launch(type) }
        }
    }
    if (showKey) PrivateSetup(code, privateHistory, { showKey = false }) { newCode ->
        scope.launch {
            try {
                if (privateSample != null && !privateSample.displayWith(PrivateChat(newCode)).encrypted) {
                    showKey = false
                    error = "This key doesn’t match the private message. Check with the sender."
                    return@launch
                }
                withContext(Dispatchers.IO) { container.session.savePrivateCode(identity, newCode) }
                code = newCode
                initialized = true
                showKey = false
                error = null
            } catch (e: Exception) { showKey = false; error = "Couldn’t save private key" }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            GrooveArtwork(
                fileId = data?.conversation?.user?.image,
                modifier = Modifier.size(38.dp),
                shape = CircleShape,
                contentDescription = data?.conversation?.user?.name,
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    data?.conversation?.user?.name ?: "Chat",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                data?.conversation?.user?.username?.let {
                    Text(
                        "@$it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val typing = data?.typing.orEmpty()
                val peer = data?.conversation?.user
                val presence = when {
                    peer?.online == true -> "Online"
                    peer?.lastSeen != null -> "Last seen ${chatDay(peer.lastSeen).lowercase()} at ${chatClock(peer.lastSeen)}"
                    else -> null
                }
                Text(
                    when {
                        reconnecting -> "Reconnecting…"
                        typing.isEmpty() && presence != null -> if (secret != null) "🔒 $presence" else presence
                        typing.isEmpty() && secret != null -> "Private · Encrypted outgoing"
                        typing.isEmpty() -> "Direct message"
                        typing.size == 1 -> "${typing.first().name} is typing…"
                        else -> "${typing.first().name} and ${typing.size - 1} more are typing…"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (typing.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = { finding = !finding; filter = "" }) {
                Icon(Icons.Rounded.Search, "Search recent messages")
            }
            IconButton(enabled = !uploading && !sending && attachment == null, onClick = { showKey = true }) {
                Icon(if (secret == null) Icons.Rounded.LockOpen else Icons.Rounded.Lock, "Private chat key")
            }
            IconButton(onClick = { showPins = true }) {
                Icon(Icons.Rounded.PushPin, "Pinned messages")
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Rounded.Delete, contentDescription = "Delete chat")
            }
        }

        if (showTiming) TimedChatSheet(conversationId, owner, text, secret,
            canCompose && !sending && attachment == null && replyTo == null && !uploading,
            dismiss = { showTiming = false }) { scheduled ->
            showTiming = false
            text = ""
            scope.launch {
                withContext(Dispatchers.IO) { cache.remove("draft/$identity") }
                if (!scheduled) refresh(full = true)
            }
            android.widget.Toast.makeText(context, if (scheduled) "Message scheduled" else "Message sent",
                android.widget.Toast.LENGTH_SHORT).show()
        }
        if (showPins) MessageMarks(owner, thread = conversationId, removed = { id ->
            val request = MessageAction("unpin", listOf(id))
            older = older.mapNotNull { it.afterAction(request) }
            data = data?.let { it.copy(messages = it.messages.mapNotNull { m -> m.afterAction(request) }) }
        }) { showPins = false }
        if (picked.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { picked = emptySet() }) { Icon(Icons.Rounded.Close, "Clear selection") }
                    Text("${picked.size} selected", Modifier.weight(1f))
                    if (chosen.size == picked.size && chosen.none { it.expiresAt != null || it.content.startsWith(PRIVATE_PREFIX) })
                        TextButton(onClick = { action = "forward" }) { Text("Forward") }
                    IconButton(onClick = { action = "delete" }) { Icon(Icons.Rounded.Delete, "Delete selected") }
                }
            }
        }
        if (finding) OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            placeholder = { Text("Search recent messages and files") }, singleLine = true)
        if (privateHistory && secret == null) TextButton(onClick = { showKey = true }) { Text("Enter your private key to reply") }
        val history = remember(older, data?.messages) { (older + data?.messages.orEmpty()).distinctBy { it.id } }
        LaunchedEffect(history) {
            val next = history.mapNotNull { it.expiryMillis() }.minOrNull() ?: return@LaunchedEffect
            delay((next - System.currentTimeMillis()).coerceAtLeast(0))
            val now = System.currentTimeMillis()
            val expired = history.filter { (it.expiryMillis() ?: Long.MAX_VALUE) <= now }.map { it.id }.toSet()
            if (expired.isNotEmpty()) {
                older = older.filterNot { it.id in expired }
                data = data?.let { it.copy(messages = it.messages.filterNot { m -> m.id in expired }) }
                picked = picked - expired
                if (selected?.id in expired) selected = null
                if (replyTo?.id in expired) replyTo = null
            }
        }
        LaunchedEffect(history, selected, replyTo) {
            if (selected?.expiresAt != null && history.none { it.id == selected?.id }) selected = null
            if (replyTo?.expiresAt != null && history.none { it.id == replyTo?.id }) replyTo = null
        }
        val displayed by androidx.compose.runtime.produceState(emptyList<ChatMessage>(), history, secret) {
            value = withContext(Dispatchers.Default) { history.map { it.displayWith(secret) } }
        }
        LaunchedEffect(displayed.firstOrNull()?.id, finding) {
            if (older.isEmpty() && displayed.isNotEmpty() && !finding && !listState.canScrollBackward)
                listState.scrollToItem(displayed.lastIndex)
        }
        Box(Modifier.weight(1f)) {
            when {
                loading && data == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    GrooveLoading(Modifier.size(38.dp))
                }
                data == null -> ChatErrorState(error ?: "Chat unavailable") {
                    scope.launch { refresh(full = true) }
                }
                else -> {
                    val messages = remember(displayed, filter, pending) {
                        (displayed + listOfNotNull(pending)).filter {
                            filter.isBlank() || it.content.contains(filter, true) || it.attachment?.name?.contains(filter, true) == true
                        }
                    }
                    if (messages.isEmpty()) {
                        EmptyState(
                            title = if (filter.isBlank()) "No messages yet" else "No matches",
                            subtitle = if (filter.isBlank()) "Send the first message or share a file." else "Try another search.",
                            icon = Icons.AutoMirrored.Rounded.Send,
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                                if (index == 0 && !finding && !reachedStart && (data?.messages?.size ?: 0) >= 100) {
                                    TextButton(enabled = !loadingOlder, modifier = Modifier.fillMaxWidth(), onClick = {
                                        loadingOlder = true
                                        scope.launch {
                                            try {
                                                refreshLock.withLock {
                                                    val batch = api.chatMessages(conversationId, before = message.id).messages
                                                    val unique = batch.filterNot { row -> history.any { it.id == row.id } }
                                                    older = unique + older
                                                    reachedStart = batch.size < 100 || unique.isEmpty()
                                                }
                                            } catch (e: CancellationException) { throw e }
                                            catch (_: Exception) { error = "Couldn’t load older messages" }
                                            finally { loadingOlder = false }
                                        }
                                    }) { Text(if (loadingOlder) "Loading…" else "Load older messages") }
                                }
                                val day = chatDay(message.createdAt)
                                if (day.isNotEmpty() && (index == 0 || day != chatDay(messages[index-1].createdAt))) {
                                    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                                            Text(day, Modifier.padding(horizontal = 12.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                MessageRow(
                                    message = message,
                                    isMine = message.userId == owner,
                                    read = chatRead(message.createdAt, data?.peerReadAt),
                                    onReply = { if (message != pending) replyTo = message },
                                    pickingMessages = picked.isNotEmpty(),
                                    checked = message.id in picked,
                                    onOptions = {
                                        if (message != pending) {
                                            if (picked.isEmpty()) selected = message else toggle(message.id)
                                        }
                                    },
                                    onOpenAttachment = { viewer = message.attachment },
                                )
                            }
                        }
                        if (listState.canScrollForward && !finding) {
                            androidx.compose.material3.SmallFloatingActionButton(
                                onClick = { scope.launch { listState.animateScrollToItem(messages.lastIndex) } },
                                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                            ) { Icon(Icons.Rounded.KeyboardArrowDown, "Jump to latest message") }
                        }
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
            if (data != null && error != null) {
                TextButton(onClick = { error = null }) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                }
            }
            replyTo?.let { reply ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Reply, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(reply.userName, style = MaterialTheme.typography.labelSmall)
                            Text(
                                reply.content.ifBlank { "Attachment" },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { replyTo = null }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, "Cancel reply", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            attachment?.let { item ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${item.name} · ${formatChatBytes(item.size)}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { attachment = null }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, "Remove attachment", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            VoiceComposer(canCompose && !sending && !uploading && attachment == null && text.isBlank(),
                { file -> upload { file to "audio/mp4" } }, { error = it }) {
                IconButton(
                    enabled = canCompose && !uploading && !sending && attachment == null,
                    onClick = { picking = true },
                ) {
                    if (uploading) GrooveLoading(Modifier.size(20.dp))
                    else Icon(Icons.Rounded.AttachFile, contentDescription = "Share music or attach a file")
                }
                IconButton(enabled = !sending && !uploading && initialized, onClick = { showTiming = true }) {
                    Icon(Icons.Rounded.Schedule, "Schedule or send a disappearing message")
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        if (it.length <= 4000) text = it
                        if (it.isEmpty()) scope.launch(Dispatchers.IO) { cache.remove("draft/$identity") }
                    },
                    placeholder = { Text(if (secret == null) "Message" else "Private message") },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(22.dp),
                    maxLines = 4,
                )
                IconButton(
                    enabled = canCompose && !sending && !uploading && (text.isNotBlank() || attachment != null),
                    onClick = {
                        val currentText = text
                        val currentAttachment = attachment
                        val currentReply = replyTo
                        if (sending || (currentText.isBlank() && currentAttachment == null)) return@IconButton
                        sending = true
                        finding = false
                        filter = ""
                        pending = ChatMessage("pending", conversationId, owner, content = currentText,
                            attachment = currentAttachment, encrypted = secret != null)
                        error = null
                        scope.launch {
                            runCatching {
                                require(secret != null || !currentText.trim().startsWith(PRIVATE_PREFIX)) { "Reserved private message prefix" }
                                val wire = secret?.seal(conversationId, owner, currentReply?.id, currentText.trim(), currentAttachment)
                                    ?: currentText
                                api.sendChatMessage(
                                    conversationId = conversationId,
                                    content = wire,
                                    attachment = if (secret == null) currentAttachment else currentAttachment?.copy(
                                        name = "private.gchat", mime = "application/octet-stream"),
                                    replyToId = currentReply?.id,
                                )
                            }.onSuccess { sent ->
                                revision++
                                val confirmed = sent.copy(replyToId = currentReply?.id,
                                    replyTo = currentReply?.takeIf { it.expiresAt == null }?.let { ChatReplyPreview(it) })
                                data = data?.let { it.copy(messages = mergeChatMessages(it.messages, listOf(confirmed))) }
                                if (text == currentText) {
                                    text = ""
                                    withContext(Dispatchers.IO) { cache.remove("draft/$identity") }
                                }
                                if (attachment == currentAttachment) attachment = null
                                if (replyTo == currentReply) replyTo = null
                            }.onFailure { error = it.message ?: "Couldn’t send message" }
                            pending = null
                            sending = false
                        }
                    },
                ) {
                    if (sending) GrooveLoading(Modifier.size(20.dp))
                    else Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete chat?") },
            text = { Text("This chat will disappear from your list. The other person keeps their copy.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        runCatching { api.deleteChatConversation(conversationId) }
                            .onSuccess {
                                data = null
                                withContext(Dispatchers.IO) {
                                    cache.remove("dm/$identity")
                                    cache.remove("draft/$identity")
                                    cache.remove("inbox/$owner")
                                }
                                onBack()
                            }
                            .onFailure { error = it.message ?: "Couldn’t delete chat" }
                        confirmDelete = false
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }

    suspend fun performAction(request: MessageAction) {
            api.applyMessageAction(conversationId, request)
            revision++
            older = older.mapNotNull { it.afterAction(request) }
            data = data?.let { it.copy(messages = it.messages.mapNotNull { m -> m.afterAction(request) }) }
            replyTo = replyTo?.afterAction(request)
            action = null
            picked = emptySet()
            if (request.action == "forward") android.widget.Toast.makeText(context, "Forwarded", android.widget.Toast.LENGTH_SHORT).show()
            else scope.launch { refresh(full = true) }
    }
    action?.let { mode ->
        MessageActionDialog(mode, chosen, owner, conversationId, onDismiss = {
            action = null
            if (picked.size == 1) picked = emptySet()
        }) { performAction(it) }
    }

    selected?.let { message ->
        MessageOptionsSheet(
            message = message,
            isMine = message.userId == session?.user?.id,
            onDismiss = { selected = null },
            onReply = {
                selected = null
                replyTo = message
            },
            onReact = { emoji ->
                scope.launch {
                    runCatching { api.reactChatMessage(message.id, emoji) }
                        .onSuccess { response ->
                            revision++
                            older = older.map { if (it.id == message.id) it.copy(reactions = response.reactions) else it }
                            val currentMessages = data?.messages ?: emptyList()
                            data = data?.copy(
                                messages = currentMessages.map {
                                    if (it.id == message.id) it.copy(reactions = response.reactions) else it
                                },
                            )
                        }
                        .onFailure { error = it.message ?: "Couldn’t react" }
                    selected = null
                }
            },
            canTransform = (older + data?.messages.orEmpty()).any {
                it.id == message.id && it.expiresAt == null && !it.content.startsWith(PRIVATE_PREFIX)
            },
            onAction = { mode ->
                selected = null
                if (mode in listOf("pin", "unpin", "save", "unsave")) {
                    scope.launch {
                        try {
                            performAction(MessageAction(mode, listOf(message.id)))
                            android.widget.Toast.makeText(context, when (mode) {
                                "pin" -> "Pinned for both people"
                                "unpin" -> "Unpinned"
                                "save" -> "Added to saved messages"
                                else -> "Removed from saved messages"
                            }, android.widget.Toast.LENGTH_SHORT).show()
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = e.message ?: "Couldn’t update message" }
                    }
                } else {
                    picked = setOf(message.id)
                    if (mode != "select") action = mode
                }
            },
        )
    }

    viewer?.let { item ->
        ChatViewer((older + data?.messages.orEmpty()).mapNotNull { it.displayWith(secret).attachment }, item) { viewer = null }
    }
}

private fun ChatReplyPreview(message: ChatMessage) = com.groove.music.data.ChatReply(
    id = message.id,
    userId = message.userId,
    userName = message.userName,
    content = message.content,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    message: ChatMessage,
    isMine: Boolean,
    read: Boolean,
    onReply: () -> Unit,
    pickingMessages: Boolean,
    checked: Boolean,
    onOptions: () -> Unit,
    onOpenAttachment: () -> Unit,
) {
    var drag by remember { mutableStateOf(0f) }
    Row(
        modifier = Modifier.fillMaxWidth().background(if (checked) MaterialTheme.colorScheme.primary.copy(alpha = .2f) else Color.Transparent, RoundedCornerShape(16.dp)),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 310.dp),
        ) {
            if (!isMine) {
                Text(
                    message.userName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 20.dp,
                    bottomStart = if (isMine) 20.dp else 6.dp,
                    bottomEnd = if (isMine) 6.dp else 20.dp,
                ),
                color = if (isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (isMine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .pointerInput(message.id) {
                        detectHorizontalDragGestures(
                            onDragStart = { drag = 0f },
                            onHorizontalDrag = { change, amount ->
                                change.consume()
                                drag += amount
                            },
                            onDragEnd = {
                                if (abs(drag) > 45f) onReply()
                            },
                        )
                    }
                    .combinedClickable(
                        onClick = { if (pickingMessages) onOptions() else if (message.attachment != null) onOpenAttachment() },
                        onLongClick = onOptions,
                    ),
            ) {
                Column(Modifier.padding(10.dp)) {
                    message.expiresAt?.let {
                        Text("Expires ${chatDay(it)} · ${chatClock(it)}", style = MaterialTheme.typography.labelSmall)
                    }
                    if (message.forwarded) Text("Forwarded", style = MaterialTheme.typography.labelSmall)
                    message.replyTo?.let { reply ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isMine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.12f)
                            else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isMine) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface,
                        ) {
                            Column(Modifier.padding(7.dp)) {
                                Text(reply.userName, style = MaterialTheme.typography.labelSmall)
                                Text(
                                    reply.content.ifBlank { "Attachment" },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    val invite = remember(message.content) { MusicInvite.parse(message.content) }
                    val link = remember(message.content) { GameLink.parse(message.content.trim()) }
                    if (link != null && !pickingMessages && message.id != "pending") {
                        val games = LocalGames.current
                        OutlinedButton(onClick = { games.show(link) }) {
                            Icon(Icons.Rounded.SportsEsports, null)
                            Text(" Join ${link.slug.replace('-', ' ')} · ${link.room}")
                        }
                    } else if (invite != null && !pickingMessages && message.id != "pending") {
                        InviteCard(invite)
                    } else if (message.content.isNotBlank()) {
                        Text(message.content, style = MaterialTheme.typography.bodyMedium)
                    }
                    message.attachment?.let { item ->
                        Spacer(Modifier.height(6.dp))
                        if (item.privateKey == null && item.mime.startsWith("image/")) {
                            ChatAsyncImage(
                                url = LocalGrooveContainer.current.api.chatFileUrl(item.fileId),
                                contentDescription = item.name,
                                modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp)),
                            )
                        } else {
                            AttachmentCard(item)
                        }
                    }
                    Text(
                        (if (message.encrypted) "🔒 " else "") + if (message.id == "pending") "Sending…" else
                            (if (message.editedAt != null) "Edited · " else "") + chatClock(message.createdAt) + when { !isMine -> ""; read -> "  ✓✓"; else -> "  ✓" },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isMine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.End).padding(top = 3.dp),
                    )
                }
            }
            if (message.reactions.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 3.dp),
                ) {
                    items(message.reactions, key = { it.emoji }) { reaction ->
                        Surface(
                            shape = CircleShape,
                            color = if (reaction.mine) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface,
                        ) {
                            Text(
                                "${reaction.emoji} ${reaction.count}",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentCard(item: ChatAttachment) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(when {
                item.mime.startsWith("audio/") -> Icons.Rounded.Mic
                item.mime.startsWith("video/") -> Icons.Rounded.Videocam
                item.mime.startsWith("image/") -> Icons.Rounded.PhotoLibrary
                else -> Icons.AutoMirrored.Rounded.InsertDriveFile
            }, null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(if (item.mime.startsWith("audio/") && item.name.startsWith("voice-")) "Voice note" else item.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${item.mime} · ${formatChatBytes(item.size)}", style = MaterialTheme.typography.labelSmall)
            }
            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun ChatAsyncImage(url: String, contentDescription: String?, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop, failed: () -> Unit = {}) {
    val container = LocalGrooveContainer.current
    val context = LocalContext.current
    val token = container.session.token()
    val model = remember(url, token) {
        val builder = ImageRequest.Builder(context)
            .data(url)
            .memoryCacheKey("chat/${container.session.session.value?.user?.id}/$url")
            .diskCachePolicy(coil3.request.CachePolicy.DISABLED)
            .crossfade(true)
        if (token != null) {
            builder.httpHeaders(
                NetworkHeaders.Builder().add("Authorization", "Bearer $token").build(),
            )
        }
        builder.build()
    }
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = scale,
        onError = { failed() },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MessageOptionsSheet(
    message: ChatMessage,
    isMine: Boolean,
    onDismiss: () -> Unit,
    onReply: () -> Unit,
    onReact: (String) -> Unit,
    canTransform: Boolean,
    onAction: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
            Text(
                "Reactions",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(reactionChoices) { emoji ->
                    Surface(
                        onClick = { onReact(emoji) },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(emoji, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(10.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            OptionRow(Icons.AutoMirrored.Rounded.Reply, "Reply") {
                onDismiss()
                onReply()
            }
            if (message.content.isNotBlank()) {
                OptionRow(Icons.Rounded.ContentCopy, "Copy text") {
                    clipboard.setText(AnnotatedString(message.content))
                    onDismiss()
                }
            }
            if (message.expiresAt == null) OptionRow(Icons.Rounded.Bookmark, if (message.saved) "Remove from saved" else "Save message") {
                onAction(if (message.saved) "unsave" else "save")
            }
            if (message.expiresAt == null) OptionRow(Icons.Rounded.PushPin, if (message.pinned) "Unpin for both" else "Pin for both") {
                onAction(if (message.pinned) "unpin" else "pin")
            }
            if (isMine && canTransform) OptionRow(Icons.Rounded.Edit, "Edit message") { onAction("edit") }
            if (canTransform) OptionRow(Icons.AutoMirrored.Rounded.Send, "Forward") { onAction("forward") }
            OptionRow(Icons.Rounded.ContentCopy, "Select messages") { onAction("select") }
            OptionRow(Icons.Rounded.Delete, "Delete…") { onAction("delete") }
        }
    }
}

@Composable
private fun OptionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun copyChatUpload(context: android.content.Context, uri: Uri): Pair<File, String>? {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri) ?: "application/octet-stream"
    val name = resolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && index >= 0) cursor.getString(index) else null
    } ?: "file"
    val safeName = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120)
    val temp = File(context.cacheDir, "chat-upload-${System.currentTimeMillis()}-$safeName")
    try {
        resolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { output ->
                val buffer = ByteArray(65536)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 50L * 1024 * 1024) { "File exceeds 50 MB" }
                    output.write(buffer, 0, count)
                }
                require(total > 0) { "This file is empty" }
            }
        } ?: return null
        return temp to mime
    } catch (e: Exception) {
        temp.delete()
        throw e
    }
}

private fun attachmentLabel(item: ChatAttachment): String {
    return when {
        item.mime.startsWith("image/") -> "Photo"
        item.mime.startsWith("video/") -> "Video"
        item.mime.startsWith("audio/") -> "Audio"
        else -> item.name
    }
}

private fun formatChatBytes(size: Long): String {
    val kb = size / 1024.0
    return when {
        size < 1024 -> "$size B"
        kb < 1024 -> String.format("%.1f KB", kb)
        kb < 1024 * 1024 -> String.format("%.1f MB", kb / 1024)
        else -> String.format("%.1f GB", kb / 1024 / 1024)
    }
}

private fun chatDay(iso: String) = runCatching {
    val day = Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate()
    when (day) {
        java.time.LocalDate.now() -> "Today"
        java.time.LocalDate.now().minusDays(1) -> "Yesterday"
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy"))
    }
}.getOrDefault("")

private fun chatClock(iso: String) = runCatching {
    Instant.parse(iso).atZone(ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
}.getOrDefault("")

private fun chatTime(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val time = Instant.parse(iso).atZone(ZoneId.systemDefault())
        val now = Instant.now().atZone(ZoneId.systemDefault())
        if (Duration.between(time.toInstant(), now.toInstant()).toHours() < 24) {
            String.format("%02d:%02d", time.hour, time.minute)
        } else {
            "${time.monthValue}/${time.dayOfMonth}"
        }
    }.getOrDefault("")
}

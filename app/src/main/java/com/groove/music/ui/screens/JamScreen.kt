package com.groove.music.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.groove.music.data.ApiException
import com.groove.music.data.JamMessage
import com.groove.music.data.JamQueueItem
import com.groove.music.data.JamState
import com.groove.music.data.Song
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.GrooveArtwork
import com.groove.music.ui.components.GrooveChip
import com.groove.music.ui.components.GrooveLoading
import com.groove.music.ui.components.PlayPauseButton
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val quickReactions = listOf("❤️", "🔥", "👏", "🎶", "🪩")

/**
 * A live jam room: the host controls playback, everyone hears it in sync,
 * adds songs to the shared playlist, votes and chats. Polls every 2s like the web.
 */
@Composable
fun JamScreen(jamId: String, onBack: () -> Unit) {
    val container = LocalGrooveContainer.current
    val player = container.player
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast = { message: String -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }

    var state by remember { mutableStateOf<JamState?>(null) }
    var messages by remember { mutableStateOf<List<JamMessage>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var dead by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var pickingForQueue by remember { mutableStateOf(false) }
    var showLeave by remember { mutableStateOf(false) }
    var section by rememberSaveable { mutableStateOf("Playlist") }
    var chatInput by remember { mutableStateOf("") }
    var msgCursor by remember { mutableStateOf<String?>(null) }

    val session by container.session.session.collectAsState()
    val myId = session?.user?.id
    val playerState by player.state.collectAsState()

    fun mergeMessages(fresh: List<JamMessage>) {
        if (fresh.isEmpty()) return
        messages = (messages + fresh).distinctBy { it.id }.sortedBy { it.createdAt }.takeLast(200)
        fresh.maxByOrNull { it.createdAt }?.createdAt?.let { msgCursor = maxOf(it, msgCursor ?: "") }
    }

    suspend fun poll(full: Boolean) {
        try {
            val response = container.api.jamState(jamId, if (full) null else msgCursor)
            state = response.jam
            dead = false
            mergeMessages(response.messages)
            error = null
            player.syncJamState(response.jam)
        } catch (e: ApiException) {
            if (e.status == 403 || e.status == 404) {
                dead = true
                error = e.message
            } else {
                error = e.message
            }
        } catch (e: IOException) {
            error = e.message ?: "Couldn’t reach this jam"
        }
    }

    LaunchedEffect(jamId) {
        player.exitJam()
        var ticks = 0
        while (isActive && !dead) {
            poll(full = ticks % 6 == 0)
            loading = false
            ticks++
            delay(if (error == null) 2000 else 5000)
        }
    }
    DisposableEffect(jamId) {
        onDispose { player.exitJam() }
    }

    val current = state
    LaunchedEffect(current?.id, current?.hostId, myId) {
        val jam = current ?: return@LaunchedEffect
        if (myId != null && !dead) {
            player.enterJam(jam.id, jam.name, jam.hostId == myId)
            player.syncJamState(jam)
        }
    }

    val jam = state
    val isHost = jam != null && jam.hostId == myId

    Column(Modifier.fillMaxSize()) {
        // header
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text(
                    jam?.name ?: "Jam",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        jam?.host?.name?.let { "Hosted by $it" } ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (jam != null) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            onClick = {
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                    as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Jam invite", jam.code))
                                toast("Invite code copied")
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Row(
                                Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    jam.code,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy invite code",
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    }
                }
            }
            if (jam != null) {
                Surface(
                    shape = CircleShape,
                    color = if (jam.isPlaying) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        if (jam.isPlaying) "LIVE" else "PAUSED",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (jam.isPlaying) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            IconButton(onClick = { showLeave = true }) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "Leave jam")
            }
        }

        when {
            dead -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    error ?: "This jam has ended",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = onBack) { Text("Back to library") }
            }
            loading && jam == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                GrooveLoading(Modifier.size(42.dp))
            }
            jam == null -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(error ?: "Couldn’t open this jam", color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Retrying…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> JamRoom(
                jam = jam,
                isHost = isHost,
                myId = myId,
                playerState = playerState,
                messages = messages,
                section = section,
                onSection = { section = it },
                chatInput = chatInput,
                onChatInput = { chatInput = it },
                onPickSong = { picking = true },
                onAddSong = { pickingForQueue = true; picking = true },
                onPlayQueueItem = { item ->
                    val rest = jam.queue.filter { it.id != item.id }.map { it.song }
                    player.playSong(item.song, listOf(item.song) + rest)
                },
                onVote = { item ->
                    val queue = jam.queue.map {
                        if (it.id == item.id) it.copy(
                            voted = !it.voted,
                            votes = it.votes + if (it.voted) -1 else 1,
                        ) else it
                    }
                    state = jam.copy(queue = queue)
                    scope.launch {
                        runCatching { container.api.voteJamSong(jamId, item.id, !item.voted) }
                            .onFailure { toast("Could not update vote") }
                    }
                },
                onRemoveQueueItem = { item ->
                    scope.launch {
                        runCatching { container.api.removeJamSong(jamId, item.id) }
                            .onSuccess {
                                state = jam.copy(queue = it)
                                toast("Removed from the jam playlist")
                            }
                            .onFailure { toast(it.message ?: "Couldn’t remove song") }
                    }
                },
                onSend = { content ->
                    scope.launch {
                        runCatching { container.api.sendJamMessage(jamId, content) }
                            .onSuccess { message ->
                                if (content == chatInput) chatInput = ""
                                mergeMessages(listOf(message))
                            }
                            .onFailure { toast(it.message ?: "Couldn’t send message") }
                    }
                },
                onToggle = { player.togglePlayPause() },
                onNext = { player.next() },
                onPrevious = { player.previous() },
            )
        }
    }

    if (showLeave) {
        AlertDialog(
            onDismissRequest = { showLeave = false },
            title = { Text(if (isHost) "End this jam?" else "Leave this jam?") },
            text = {
                Text(
                    if (isHost) "You are the host — the jam ends for everyone."
                    else "You can rejoin with the invite code while it's live.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showLeave = false
                    scope.launch {
                        runCatching { container.api.leaveJam(jamId) }
                        player.exitJam()
                        onBack()
                    }
                }) { Text(if (isHost) "End jam" else "Leave") }
            },
            dismissButton = { TextButton(onClick = { showLeave = false }) { Text("Cancel") } },
        )
    }

    if (picking) {
        JamSongPicker(
            forQueue = pickingForQueue,
            existing = jam?.queue?.map { it.song.id }?.toSet() ?: emptySet(),
            onDismiss = { picking = false; pickingForQueue = false },
            onPick = { song ->
                if (pickingForQueue) {
                    scope.launch {
                        runCatching { container.api.addJamSong(jamId, song.id) }
                            .onSuccess { queue ->
                                state = state?.copy(queue = queue)
                                toast("Added “${song.title}” to the jam playlist")
                            }
                            .onFailure { toast(it.message ?: "Couldn’t add song") }
                    }
                } else {
                    val queue = state?.queue?.map { it.song } ?: emptyList()
                    player.playSong(song, listOf(song) + queue)
                    picking = false
                }
            },
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.JamRoom(
    jam: JamState,
    isHost: Boolean,
    myId: String?,
    playerState: com.groove.music.playback.PlayerUiState,
    messages: List<JamMessage>,
    section: String,
    onSection: (String) -> Unit,
    chatInput: String,
    onChatInput: (String) -> Unit,
    onPickSong: () -> Unit,
    onAddSong: () -> Unit,
    onPlayQueueItem: (JamQueueItem) -> Unit,
    onVote: (JamQueueItem) -> Unit,
    onRemoveQueueItem: (JamQueueItem) -> Unit,
    onSend: (String) -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val playing = playerState.current

    // Now playing card
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GrooveArtwork(
                fileId = playing?.coverFileId ?: jam.currentSong?.coverFileId,
                modifier = Modifier.size(76.dp),
                shape = RoundedCornerShape(20.dp),
                contentDescription = playing?.title,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "NOW PLAYING",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (playing != null) {
                    Text(
                        playing.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        playing.primaryArtist.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        if (isHost) "Pick a song to start the jam" else "Waiting for the host…",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!isHost) {
                    Text(
                        "The host controls playback — you hear it in sync.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (isHost) {
                IconButton(onClick = onPrevious) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous")
                }
                PlayPauseButton(playerState.isPlaying, playerState.isBuffering, onToggle, size = 44.dp)
                IconButton(onClick = onNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next")
                }
                IconButton(onClick = onPickSong) {
                    Icon(Icons.Rounded.Search, contentDescription = "Pick a song")
                }
            }
        }
    }

    // Sections
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("Playlist" to Icons.Rounded.Add, "People" to Icons.Rounded.Groups).forEach { (label, icon) ->
            GrooveChip(
                selected = section == label,
                onClick = { onSection(label) },
                label = { Text(label) },
                leadingIcon = { Icon(icon, null, modifier = Modifier.size(16.dp)) },
            )
        }
        GrooveChip(
            selected = section == "Chat",
            onClick = { onSection("Chat") },
            label = { Text("Chat") },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Send, null, modifier = Modifier.size(16.dp)) },
        )
    }

    Box(Modifier.weight(1f).fillMaxWidth()) {
        when (section) {
            "Playlist" -> JamQueueSection(jam, isHost, myId, onAddSong, onPlayQueueItem, onVote, onRemoveQueueItem)
            "People" -> JamPeopleSection(jam)
            else -> JamChatSection(jam, messages, myId)
        }
    }

    if (section == "Chat") {
        Column {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                quickReactions.forEach { emoji ->
                    TextButton(onClick = { onSend(emoji) }) {
                        Text(emoji, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = chatInput,
                    onValueChange = onChatInput,
                    placeholder = { Text("Message the jam…") },
                    singleLine = true,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    enabled = chatInput.isNotBlank(),
                    onClick = { onSend(chatInput.trim()) },
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                }
            }
        }
    }
}

@Composable
private fun JamQueueSection(
    jam: JamState,
    isHost: Boolean,
    myId: String?,
    onAddSong: () -> Unit,
    onPlayQueueItem: (JamQueueItem) -> Unit,
    onVote: (JamQueueItem) -> Unit,
    onRemoveQueueItem: (JamQueueItem) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Jam playlist",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${jam.queue.size} up next",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onAddSong,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add song")
                }
            }
        }
        if (jam.queue.isEmpty()) {
            item {
                Text(
                    if (isHost) "Nothing queued yet — add songs and play through them for everyone."
                    else "Nothing queued yet — add songs and the host can play them for everyone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                )
            }
        }
        items(jam.queue, key = { it.id }) { item ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = isHost) { onPlayQueueItem(item) }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GrooveArtwork(
                    fileId = item.song.coverFileId,
                    modifier = Modifier.size(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    contentDescription = item.song.title,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.song.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${item.song.primaryArtist.name} · added by ${item.addedByName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    onClick = { onVote(item) },
                    shape = CircleShape,
                    color = if (item.voted) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Row(
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Rounded.ThumbUp,
                            contentDescription = null,
                            tint = if (item.voted) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            item.votes.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (item.voted) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (isHost || item.addedById == myId) {
                    IconButton(onClick = { onRemoveQueueItem(item) }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Remove from jam playlist",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JamPeopleSection(jam: JamState) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Text(
                "${jam.participants.size} in this jam",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        items(jam.participants, key = { it.id }) { participant ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    GrooveArtwork(
                        fileId = participant.image,
                        modifier = Modifier.size(44.dp),
                        shape = CircleShape,
                        contentDescription = participant.name,
                    )
                    if (participant.isHost) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.BottomEnd).size(16.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    "H",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(participant.name, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.weight(1f))
                if (participant.isHost) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(
                            "Host",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JamChatSection(jam: JamState, messages: List<JamMessage>, myId: String?) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    ) {
        if (messages.isEmpty()) {
            item {
                Text(
                    "No messages yet — say hi",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        items(messages, key = { it.id }) { message ->
            val mine = message.userId == myId
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
            ) {
                Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    if (!mine) {
                        Text(
                            message.userName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = if (mine) 16.dp else 4.dp,
                            topEnd = if (mine) 4.dp else 16.dp,
                            bottomStart = 16.dp,
                            bottomEnd = 16.dp,
                        ),
                        color = if (mine) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.widthIn(max = 300.dp),
                    ) {
                        Text(
                            message.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Search-and-pick dialog, mirroring the playlist AddSongsDialog. */
@Composable
private fun JamSongPicker(
    forQueue: Boolean,
    existing: Set<String>,
    onDismiss: () -> Unit,
    onPick: (Song) -> Unit,
) {
    val container = LocalGrooveContainer.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(350)
        searching = true
        runCatching { container.api.search(q).songs }
            .onSuccess { results = it }
            .onFailure { results = emptyList() }
        searching = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (forQueue) "Add to the jam playlist" else "Pick a song for the jam") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    placeholder = { Text("Search songs") },
                    singleLine = true,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                if (searching) {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        GrooveLoading(Modifier.size(32.dp))
                    }
                } else {
                    LazyColumn(Modifier.height(260.dp)) {
                        items(results, key = { it.id }) { song ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GrooveArtwork(
                                    fileId = song.coverFileId,
                                    modifier = Modifier.size(42.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    contentDescription = song.title,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        song.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        song.primaryArtist.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TextButton(
                                    enabled = if (forQueue) song.id !in existing else true,
                                    onClick = { onPick(song) },
                                ) {
                                    Text(if (forQueue && song.id in existing) "Added" else if (forQueue) "Add" else "Play")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

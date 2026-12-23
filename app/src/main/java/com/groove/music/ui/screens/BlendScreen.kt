package com.groove.music.ui.screens

import androidx.lifecycle.repeatOnLifecycle
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.groove.music.data.BlendDetail
import com.groove.music.data.Song
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.EmptyState
import com.groove.music.ui.components.GrooveArtwork
import com.groove.music.ui.components.GrooveLoading
import com.groove.music.ui.components.SongRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A shared collaborative playlist: taste match, members, and a tracklist everyone builds. */
@Composable
fun BlendScreen(blendId: String, onBack: () -> Unit) {
    val container = LocalGrooveContainer.current
    val player = container.player
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast = { message: String -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }

    var blend by remember { mutableStateOf<BlendDetail?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    var showLeave by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }

    val session by container.session.session.collectAsState()
    val myId = session?.user?.id

    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(blendId, refreshKey, lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            loading = blend == null
            while (true) {
                try {
                    blend = container.api.blend(blendId)
                    error = null
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.message ?: "Couldn’t load this blend"
                    if (e is com.groove.music.data.ApiException && e.status in listOf(403, 404)) {
                        blend = null
                        break
                    }
                } finally { loading = false }
                kotlinx.coroutines.delay(if (error == null) 10000L else 30000L)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text(
                    blend?.name ?: "Blend",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (blend != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${blend!!.members.size} members",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            onClick = {
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                    as android.content.ClipboardManager
                                clipboard.setPrimaryClip(
                                    android.content.ClipData.newPlainText("Blend invite", blend!!.code),
                                )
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
                                    blend!!.code,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy invite code",
                                    modifier = Modifier.size(12.dp))
                            }
                        }
                    }
                }
            }
            IconButton(onClick = { showLeave = true }) {
                val isOwner = blend != null && blend!!.ownerId == myId
                Icon(
                    if (isOwner) Icons.Rounded.Delete else Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = if (isOwner) "Delete blend" else "Leave blend",
                )
            }
        }

        when {
            loading && blend == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                GrooveLoading(Modifier.size(42.dp))
            }
            error != null && blend == null -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { refreshKey++ }) { Text("Try again") }
            }
            else -> {
                val data = blend ?: return@Column
                val songs = data.songs.map { it.song }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            Surface(
                                shape = RoundedCornerShape(26.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(56.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    "${data.tasteMatch}%",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(14.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text("Taste match", style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "Based on liked songs across members",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        data.members.take(8).forEach { member ->
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier.width(56.dp),
                                            ) {
                                                Box {
                                                    GrooveArtwork(
                                                        fileId = member.image,
                                                        modifier = Modifier.size(44.dp),
                                                        shape = CircleShape,
                                                        contentDescription = member.name,
                                                    )
                                                    if (member.isOwner) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.align(Alignment.BottomEnd).size(14.dp),
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    Icons.Rounded.Star,
                                                                    contentDescription = "Owner",
                                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                                    modifier = Modifier.size(10.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                Text(
                                                    member.name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Tracklist", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${data.songs.size} songs · everyone adds together",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Button(
                                    onClick = { showAdd = true },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add songs")
                                }
                            }
                            if (songs.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { player.play(songs, 0) },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play")
                                    }
                                    Surface(
                                        onClick = { player.play(songs.shuffled(), 0) },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Shuffle", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    if (data.songs.isEmpty()) {
                        item {
                            EmptyState(
                                title = "Empty blend",
                                subtitle = "Add the first songs — everything members add shows up here.",
                                icon = Icons.Rounded.Favorite,
                            )
                        }
                    }
                    itemsIndexed(data.songs, key = { _, song -> song.id }) { _, blendSong ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SongRow(
                                song = blendSong.song,
                                onClick = { player.playSong(blendSong.song, songs) },
                                onRemove = {
                                    scope.launch {
                                        runCatching { container.api.removeBlendSong(blendId, blendSong.id) }
                                            .onSuccess {
                                                toast("Removed from blend")
                                                refreshKey++
                                            }
                                            .onFailure { toast(it.message ?: "Couldn’t remove song") }
                                    }
                                },
                                removeLabel = "Remove from blend",
                                onMessage = toast,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                blendSong.addedByName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(66.dp).padding(end = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    val isOwner = blend != null && blend!!.ownerId == myId
    if (showLeave) {
        AlertDialog(
            onDismissRequest = { showLeave = false },
            title = { Text(if (isOwner) "Delete this blend?" else "Leave this blend?") },
            text = {
                Text(
                    if (isOwner) "The blend and its tracklist are removed for everyone."
                    else "You can rejoin any time with the invite code.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showLeave = false
                    scope.launch {
                        runCatching { container.api.leaveBlend(blendId) }
                            .onSuccess { onBack() }
                            .onFailure { toast(it.message ?: "Couldn’t leave blend") }
                    }
                }) { Text(if (isOwner) "Delete" else "Leave") }
            },
            dismissButton = { TextButton(onClick = { showLeave = false }) { Text("Cancel") } },
        )
    }

    if (showAdd) {
        AddToBlendDialog(
            blendId = blendId,
            existing = blend?.songs?.map { it.id }?.toSet() ?: emptySet(),
            onDismiss = { showAdd = false },
            onAdded = { refreshKey++ },
        )
    }
}

@Composable
private fun AddToBlendDialog(
    blendId: String,
    existing: Set<String>,
    onDismiss: () -> Unit,
    onAdded: () -> Unit,
) {
    val container = LocalGrooveContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var addingId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(350)
        loading = true
        runCatching { container.api.search(q).songs }
            .onSuccess { results = it }
            .onFailure { results = emptyList() }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add songs to the blend") },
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
                if (loading) {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        GrooveLoading(Modifier.size(32.dp))
                    }
                } else {
                    LazyColumn(Modifier.height(260.dp)) {
                        itemsIndexed(results, key = { _, song -> song.id }) { _, song ->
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
                                    enabled = addingId == null && song.id !in existing,
                                    onClick = {
                                        addingId = song.id
                                        scope.launch {
                                            runCatching { container.api.addBlendSong(blendId, song.id) }
                                                .onSuccess {
                                                    Toast.makeText(context, "Added to the blend", Toast.LENGTH_SHORT).show()
                                                    onAdded()
                                                }
                                                .onFailure {
                                                    Toast.makeText(
                                                        context,
                                                        it.message ?: "Couldn’t add song",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            addingId = null
                                        }
                                    },
                                ) { Text(if (song.id in existing) "Added" else "Add") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

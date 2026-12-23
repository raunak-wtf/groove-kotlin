package com.groove.music.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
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
import androidx.compose.ui.unit.dp
import com.groove.music.data.PlaylistDetail
import com.groove.music.data.Song
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.EmptyState
import com.groove.music.ui.components.GrooveArtwork
import com.groove.music.ui.components.GrooveLoading
import com.groove.music.ui.components.SongRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PlaylistScreen(playlistId: String, onBack: () -> Unit) {
    val container = LocalGrooveContainer.current
    val player = container.player
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var playlist by remember { mutableStateOf<PlaylistDetail?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    var showDelete by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val toast = { message: String -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }

    LaunchedEffect(playlistId, refreshKey) {
        loading = playlist == null
        runCatching { container.api.playlist(playlistId) }
            .onSuccess {
                playlist = it
                error = null
            }
            .onFailure { error = it.message ?: "Couldn’t load this playlist" }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                "Playlist",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (playlist?.owner == true) {
                IconButton(onClick = { showAdd = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add songs")
                }
                IconButton(onClick = { showDelete = true }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete playlist")
                }
            }
        }
        when {
            loading && playlist == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                GrooveLoading(Modifier.size(42.dp))
            }
            error != null && playlist == null -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { refreshKey++ }) { Text("Try again") }
            }
            else -> {
                val data = playlist ?: return@Column
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    item {
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GrooveArtwork(
                                    fileId = data.coverFileId,
                                    modifier = Modifier.size(116.dp),
                                    shape = RoundedCornerShape(30.dp),
                                    contentDescription = data.name,
                                )
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        data.name,
                                        style = MaterialTheme.typography.headlineSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (data.description.isNotBlank()) {
                                        Text(
                                            data.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        "${data.songs.size} songs · by ${data.ownerName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            if (data.songs.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { player.play(data.songs, 0) },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play all")
                                    }
                                    Surface(
                                        onClick = { player.play(data.songs.shuffled(), 0) },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Shuffle", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (data.songs.isEmpty()) {
                        item {
                            EmptyState(
                                title = "This playlist is empty",
                                subtitle = if (data.owner) "Tap + to add songs from your library." else "Songs added to this playlist will appear here.",
                            )
                        }
                    }
                    itemsIndexed(data.songs, key = { _, song -> song.id }) { index, song ->
                        SongRow(
                            song = song,
                            index = index,
                            onClick = { player.playSong(song, data.songs) },
                            onRemove = if (data.owner) {
                                {
                                    scope.launch {
                                        runCatching { container.api.removeFromPlaylist(playlistId, song) }
                                            .onSuccess {
                                                toast("Removed from playlist")
                                                refreshKey++
                                            }
                                            .onFailure { toast(it.message ?: "Couldn’t remove song") }
                                    }
                                }
                            } else null,
                            removeLabel = "Remove from playlist",
                            onMessage = toast,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
            }
        }
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete playlist?") },
            text = { Text("“${playlist?.name ?: "This playlist"}” will be moved to recently deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    scope.launch {
                        runCatching { container.api.deletePlaylist(playlistId) }
                            .onSuccess {
                                toast("Playlist deleted")
                                onBack()
                            }
                            .onFailure { toast(it.message ?: "Couldn’t delete playlist") }
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("Cancel") }
            },
        )
    }

    if (showAdd) {
        AddSongsDialog(
            playlistId = playlistId,
            onDismiss = { showAdd = false },
            onAdded = { refreshKey++ },
        )
    }
}

@Composable
private fun AddSongsDialog(
    playlistId: String,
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
        title = { Text("Add songs") },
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
                                IconButton(
                                    enabled = addingId == null,
                                    onClick = {
                                        addingId = song.id
                                        scope.launch {
                                            runCatching { container.api.addToPlaylist(playlistId, song) }
                                                .onSuccess {
                                                    Toast.makeText(context, "Added to playlist", Toast.LENGTH_SHORT).show()
                                                    onAdded()
                                                }
                                                .onFailure {
                                                    Toast.makeText(context, it.message ?: "Couldn’t add song", Toast.LENGTH_SHORT).show()
                                                }
                                            addingId = null
                                        }
                                    },
                                ) {
                                    if (addingId == song.id) GrooveLoading(Modifier.size(20.dp))
                                    else Icon(Icons.Rounded.Add, contentDescription = "Add ${song.title}")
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

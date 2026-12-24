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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.groove.music.data.JamListItem
import com.groove.music.data.LibraryResponse
import com.groove.music.data.PlaylistSummary
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.EmptyState
import com.groove.music.ui.components.GrooveArtwork
import com.groove.music.ui.components.SongArtwork
import com.groove.music.ui.components.downloadProgress
import com.groove.music.ui.components.GrooveChip
import com.groove.music.ui.components.GrooveLoading
import com.groove.music.ui.components.SongRow
import kotlinx.coroutines.launch

private val libraryTabs = listOf("Liked", "Playlists", "Jams", "Blends", "History", "Queue", "Downloads", "Artists")

@Composable
fun LibraryScreen(
    onOpenPlaylist: (String) -> Unit,
    onOpenJam: (String) -> Unit = {},
    onOpenBlend: (String) -> Unit = {},
) {
    val container = LocalGrooveContainer.current
    val player = container.player
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf("Liked") }
    var library by remember { mutableStateOf<LibraryResponse?>(null) }
    var playlists by remember { mutableStateOf<List<PlaylistSummary>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    var showCreate by remember { mutableStateOf(false) }
    var showCreateJam by remember { mutableStateOf(false) }
    var showJoinJam by remember { mutableStateOf(false) }
    var showCreateBlend by remember { mutableStateOf(false) }
    var showJoinBlend by remember { mutableStateOf(false) }
    val downloads by container.downloads.downloads.collectAsState()
    val toast = { message: String -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }

    var shared by remember(tab) { mutableStateOf<com.groove.music.data.SharedCollection?>(null) }
    var jams by remember { mutableStateOf<List<JamListItem>?>(null) }
    var blends by remember { mutableStateOf<List<com.groove.music.data.BlendSummary>?>(null) }
    LaunchedEffect(refreshKey, tab) {
        if (tab == "History" || tab == "Queue") {
            loading = true
            error = null
            try { shared = container.api.shared(tab.lowercase(java.util.Locale.ROOT)) }
            catch (e: java.io.IOException) { error = e.message }
            finally { loading = false }
            return@LaunchedEffect
        }
        if (tab == "Jams") {
            loading = jams == null
            runCatching { container.api.myJams() }
                .onSuccess { jams = it; error = null }
                .onFailure { error = it.message ?: "Couldn’t load your jams" }
            loading = false
            return@LaunchedEffect
        }
        if (tab == "Blends") {
            loading = blends == null
            runCatching { container.api.myBlends() }
                .onSuccess { blends = it; error = null }
                .onFailure { error = it.message ?: "Couldn’t load your blends" }
            loading = false
            return@LaunchedEffect
        }
        if (tab == "Downloads") { loading = false; return@LaunchedEffect }
        loading = library == null
        runCatching {
            val original = container.api.library()
            val lib = if (tab != "Liked") original else try {
                original.copy(likedSongs = container.api.shared("likes").songs)
            } catch (_: java.io.IOException) { original }
            val lists = if (tab == "Playlists") container.api.playlists() else playlists
            lib to lists
        }.onSuccess { (lib, lists) ->
            library = lib
            playlists = lists
            error = null
        }.onFailure {
            error = it.message ?: "Couldn’t load your library"
        }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
            Text(
                "Your Library",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(libraryTabs) { item ->
                    GrooveChip(
                        selected = tab == item,
                        onClick = { tab = item },
                        label = { Text(item) },
                        leadingIcon = {
                            Icon(
                                when (item) {
                                    "Liked" -> Icons.Rounded.Favorite
                                    "Playlists" -> Icons.AutoMirrored.Rounded.QueueMusic
                                    "Jams" -> Icons.Rounded.Radio
                                    "Blends" -> Icons.Rounded.FavoriteBorder
                                    "Downloads" -> Icons.Rounded.DownloadDone
                                    else -> Icons.Rounded.People
                                },
                                null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }
        }

        when {
            loading && tab != "Downloads" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                GrooveLoading(Modifier.size(42.dp))
            }
            error != null && (library == null || tab in listOf("Queue", "History", "Jams", "Blends")) && tab != "Downloads" -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { refreshKey++ }) { Text("Try again") }
            }
            tab == "History" || tab == "Queue" -> {
                val page = shared ?: return@Column
                LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (tab == "Queue" && page.index in page.songs.indices) {
                                Button(onClick = { player.resumeShared(page.songs, page.index, page.position) }) {
                                    Text("Resume · " + formatTimeShared(page.position))
                                }
                            }
                            androidx.compose.material3.TextButton(onClick = { refreshKey++ }) { Text("Refresh") }
                        }
                    }
                    if (page.songs.isEmpty()) item { Text("Play a track to see it here.", Modifier.padding(20.dp)) }
                    itemsIndexed(page.songs) { i, song ->
                        SongRow(song, { player.play(page.songs, i) }, index = i, onMessage = toast)
                    }
                }
            }
            tab == "Liked" -> {
                val liked = library?.likedSongs ?: emptyList()
                if (liked.isEmpty()) {
                    EmptyState(
                        title = "No liked songs yet",
                        subtitle = "Tap the heart on any song to keep it here.",
                        icon = Icons.Rounded.Favorite,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(96.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.Favorite,
                                            null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(40.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Liked Songs", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "${liked.size} songs",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { player.play(liked, 0) },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Play")
                                        }
                                        Surface(
                                            onClick = { player.play(liked.shuffled(), 0) },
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
                            }
                        }
                        itemsIndexed(liked, key = { _, song -> song.id }) { index, song ->
                            SongRow(
                                song = song,
                                index = index,
                                onClick = { player.playSong(song, liked) },
                                onMessage = toast,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                }
            }
            tab == "Playlists" -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Button(
                                onClick = { showCreate = true },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("New playlist")
                            }
                        }
                    }
                    if (playlists.isEmpty()) {
                        item {
                            EmptyState(
                                title = "No playlists yet",
                                subtitle = "Create a playlist and start collecting your favorites.",
                                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                            )
                        }
                    }
                    items(playlists, key = { it.id }) { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPlaylist(playlist.id) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GrooveArtwork(
                                fileId = playlist.coverFileId,
                                modifier = Modifier.size(58.dp),
                                shape = RoundedCornerShape(18.dp),
                                contentDescription = playlist.name,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    playlist.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${playlist.songCount} songs",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            tab == "Jams" -> {
                val myJams = jams ?: emptyList()
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { showCreateJam = true },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Host a Jam")
                            }
                            TextButton(onClick = { showJoinJam = true }) { Text("Join with code") }
                            TextButton(onClick = { refreshKey++ }) { Text("Refresh") }
                        }
                    }
                    if (myJams.isEmpty()) {
                        item {
                            EmptyState(
                                title = "No active jams",
                                subtitle = "Host a Jam and share the invite code — friends join instantly and hear what you play, in sync.",
                                icon = Icons.Rounded.Radio,
                            )
                        }
                    }
                    items(myJams, key = { it.id }) { jam ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenJam(jam.id) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.size(58.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Radio,
                                        null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    jam.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "Hosted by ${jam.hostName}" + if (jam.isPlaying) " · LIVE" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                jam.code,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            tab == "Blends" -> {
                val myBlends = blends ?: emptyList()
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { showCreateBlend = true },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("New Blend")
                            }
                            TextButton(onClick = { showJoinBlend = true }) { Text("Join with code") }
                            TextButton(onClick = { refreshKey++ }) { Text("Refresh") }
                        }
                    }
                    if (myBlends.isEmpty()) {
                        item {
                            EmptyState(
                                title = "No blends yet",
                                subtitle = "Create a Blend, invite friends with the code, and mix your favorites into one playlist.",
                                icon = Icons.Rounded.Favorite,
                            )
                        }
                    }
                    items(myBlends, key = { it.id }) { blend ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenBlend(blend.id) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.size(58.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Favorite,
                                        null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    blend.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "Created by ${blend.ownerName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                blend.code,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            tab == "Downloads" -> {
                val queued by container.downloads.queued.collectAsState()
                val wifiOnly by container.settings.wifiOnlyDownloads.collectAsState()
                val entries = remember(downloads) { downloads.values.sortedByDescending { it.downloadedAt } }
                val totalBytes = entries.sumOf { it.sizeBytes }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Offline music", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${entries.size} songs · ${formatBytes(totalBytes)} used",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (entries.isNotEmpty()) {
                                TextButton(onClick = { container.downloads.clearAll() }) {
                                    Text("Clear all")
                                }
                            }
                        }
                    }
                    items(queued.values.toList(), key = { "pending-${it.id}" }) { song ->
                        val percent = downloadProgress(song.id)
                        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            SongArtwork(song, Modifier.size(52.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleSmall)
                                Text(when (percent) {
                                    null, 0 -> if (wifiOnly) "Queued · Wi-Fi only" else "Queued"
                                    -1 -> "Downloading"
                                    else -> "Downloading · $percent%"
                                }, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { container.downloads.cancel(song.id) }) { Text("Cancel") }
                        }
                    }
                    if (entries.isEmpty() && queued.isEmpty()) {
                        item {
                            EmptyState(
                                title = "Nothing downloaded yet",
                                subtitle = "Download songs to listen offline — available only in the Android app.",
                                icon = Icons.Rounded.DownloadDone,
                            )
                        }
                    }
                    items(entries, key = { it.song.id }) { entry ->
                        SongRow(
                            song = entry.song,
                            onClick = { player.playSong(entry.song, entries.map { it.song }) },
                            onRemove = {
                                container.downloads.remove(entry.song.id)
                                toast("Download removed")
                            },
                            removeLabel = "Remove download",
                            onMessage = toast,
                        )
                    }
                }
            }
            tab == "Artists" -> {
                val artists = library?.followingArtists ?: emptyList()
                if (artists.isEmpty()) {
                    EmptyState(
                        title = "No followed artists",
                        subtitle = "Follow artists from their profile to see them here.",
                        icon = Icons.Rounded.People,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(artists, key = { it.id }) { artist ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GrooveArtwork(
                                    fileId = artist.avatarFileId,
                                    modifier = Modifier.size(52.dp),
                                    shape = CircleShape,
                                    contentDescription = artist.name,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(artist.name, style = MaterialTheme.typography.titleMedium)
                                    if (artist.genre.isNotBlank()) {
                                        Text(
                                            artist.genre,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var saving by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!saving) showCreate = false },
            title = { Text("New playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && !saving,
                    onClick = {
                        saving = true
                        scope.launch {
                            runCatching { container.api.createPlaylist(name.trim()) }
                                .onSuccess {
                                    showCreate = false
                                    toast("Playlist created")
                                    refreshKey++
                                }
                                .onFailure {
                                    toast(it.message ?: "Couldn’t create playlist")
                                }
                            saving = false
                        }
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { showCreate = false }) { Text("Cancel") }
            },
        )
    }

    if (showCreateJam) {
        InviteNameDialog(
            title = "Host a new Jam",
            fieldLabel = "Jam name",
            confirmLabel = "Start Jamming",
            hint = "You become the host — everything you play streams to everyone in the Jam, in sync.",
            onDismiss = { showCreateJam = false },
            onSubmit = { name, done ->
                scope.launch {
                    runCatching { container.api.createJam(name) }
                        .onSuccess { jam ->
                            showCreateJam = false
                            onOpenJam(jam.id)
                        }
                        .onFailure { toast(it.message ?: "Couldn’t create jam") }
                    done()
                }
            },
        )
    }

    if (showJoinJam) {
        InviteCodeDialog(
            title = "Join a Jam",
            onDismiss = { showJoinJam = false },
            onSubmit = { code, done ->
                scope.launch {
                    runCatching { container.api.joinJam(code) }
                        .onSuccess { jam ->
                            showJoinJam = false
                            onOpenJam(jam.id)
                        }
                        .onFailure { toast(it.message ?: "Couldn’t join jam") }
                    done()
                }
            },
        )
    }

    if (showCreateBlend) {
        InviteNameDialog(
            title = "Create a Blend",
            fieldLabel = "Blend name",
            confirmLabel = "Create Blend",
            hint = "Share the invite code — everyone adds songs and you see your taste match.",
            onDismiss = { showCreateBlend = false },
            onSubmit = { name, done ->
                scope.launch {
                    runCatching { container.api.createBlend(name) }
                        .onSuccess { blend ->
                            showCreateBlend = false
                            onOpenBlend(blend.id)
                        }
                        .onFailure { toast(it.message ?: "Couldn’t create blend") }
                    done()
                }
            },
        )
    }

    if (showJoinBlend) {
        InviteCodeDialog(
            title = "Join a Blend",
            onDismiss = { showJoinBlend = false },
            onSubmit = { code, done ->
                scope.launch {
                    runCatching { container.api.joinBlend(code) }
                        .onSuccess { blend ->
                            showJoinBlend = false
                            onOpenBlend(blend.id)
                        }
                        .onFailure { toast(it.message ?: "Couldn’t join blend") }
                    done()
                }
            },
        )
    }
}

@Composable
internal fun InviteNameDialog(
    title: String,
    fieldLabel: String,
    confirmLabel: String,
    hint: String,
    onDismiss: () -> Unit,
    onSubmit: (name: String, done: () -> Unit) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(fieldLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && name.isNotBlank(),
                onClick = {
                    saving = true
                    onSubmit(name.trim()) { saving = false }
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun InviteCodeDialog(
    title: String,
    onDismiss: () -> Unit,
    onSubmit: (code: String, done: () -> Unit) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.uppercase().take(6) },
                label = { Text("Invite code") },
                placeholder = { Text("E.g. K7QP2M") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = !saving && code.isNotBlank(),
                onClick = {
                    saving = true
                    onSubmit(code.trim()) { saving = false }
                },
            ) { Text("Join") }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") }
        },
    )
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb < 1) "${(bytes / 1024)} KB" else String.format(java.util.Locale.getDefault(), "%.1f MB", mb)
}

private fun formatTimeShared(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

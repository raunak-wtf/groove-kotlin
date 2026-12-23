package com.groove.music.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.groove.music.data.Release
import com.groove.music.data.Song
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.GrooveArtwork
import com.groove.music.ui.components.SongRow
import kotlinx.coroutines.CancellationException

@Composable
fun AlbumScreen() {
    val container = LocalGrooveContainer.current
    var albums by remember { mutableStateOf<List<Release>?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(retry) {
        failed = false
        try { albums = container.api.releases() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    BackHandler(selected != null) { selected = null }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp)) {
        val album = albums?.find { it.id == selected }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 14.dp)) {
            if (album != null) IconButton({ selected = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text(album?.kind ?: "Albums & EPs", style = MaterialTheme.typography.headlineMedium)
        }
        when {
            failed -> OutlinedButton({ retry++ }) { Text("Retry album list") }
            albums == null -> CircularProgressIndicator()
            albums.isNullOrEmpty() -> Text("No releases yet")
            else -> AnimatedContent(album, label = "Album details") { release ->
                if (release == null) LazyVerticalGrid(GridCells.Adaptive(138.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(albums.orEmpty(), key = { it.id }) { item ->
                        Column(Modifier.clickable { selected = item.id }) {
                            GrooveArtwork(item.coverFileId, Modifier.fillMaxWidth().aspectRatio(1f))
                            Text(item.title, Modifier.padding(top = 8.dp), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Text(item.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else ReleaseView(release)
            }
        }
    }
}

@Composable
private fun ReleaseView(album: Release) {
    val container = LocalGrooveContainer.current
    var tracks by remember(album.id) { mutableStateOf<List<Song>?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(album.id, retry) {
        failed = false
        try { tracks = container.api.releaseTracks(album.id) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    val queue = tracks.orEmpty()
    LazyColumn(horizontalAlignment = Alignment.CenterHorizontally) {
        item {
            GrooveArtwork(album.coverFileId ?: queue.firstOrNull()?.coverFileId,
                Modifier.widthIn(max = 310.dp).fillMaxWidth(.82f).aspectRatio(1f), RoundedCornerShape(28.dp))
            Text(album.title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineMedium)
            Text(listOfNotNull(album.artist, album.year?.toString(), "${album.tracks.size} tracks").joinToString(" · "))
            when {
                failed -> OutlinedButton({ retry++ }) { Text("Retry tracks") }
                tracks == null -> CircularProgressIndicator()
                queue.isEmpty() -> Text("No tracks available")
                else -> Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button({ container.player.playSong(queue.first(), queue) }) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Text("Play album")
                    }
                    FilledTonalButton({
                        val order = queue.shuffled()
                        container.player.playSong(order.first(), order)
                    }, enabled = queue.size > 1) {
                        Icon(Icons.Rounded.Shuffle, null)
                        Text("Shuffle")
                    }
                }
            }
        }
        itemsIndexed(queue) { i, song ->
            SongRow(song, onClick = { container.player.playSong(song, queue) }, index = i)
        }
    }
}

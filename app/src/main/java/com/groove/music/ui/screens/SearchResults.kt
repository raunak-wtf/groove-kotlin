package com.groove.music.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.groove.music.data.sameRecording
import com.groove.music.data.Song
import com.groove.music.ui.components.SongArtwork
import com.groove.music.ui.components.downloadProgress
import com.groove.music.data.YouTubeSource
import com.groove.music.data.YouTubeTrack
import com.groove.music.ui.LocalGrooveContainer
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import com.groove.music.data.SearchResponse
import com.groove.music.data.mergeSearch
import com.groove.music.ui.components.SongRow
import com.groove.music.ui.components.GrooveLoading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun SearchResults(query: String) {
    val ui = com.groove.music.ui.LocalUiOptions.current
    val listening = LocalGrooveContainer.current.listening
    val api = LocalGrooveContainer.current.api
    val player = LocalGrooveContainer.current.player
    val store = LocalGrooveContainer.current.downloads
    val downloads by store.downloads.collectAsState()
    val context = LocalContext.current
    var tracks by remember(query) { mutableStateOf(emptyList<YouTubeTrack>()) }
    var attempt by remember(query) { mutableIntStateOf(0) }
    var loading by remember(query, attempt) { mutableStateOf(query.length >= 2 && (!query.contains("://") || YouTubeSource.videoId(query) != null)) }
    var failed by remember(query, attempt) { mutableStateOf(false) }
    val link = remember(query) { YouTubeSource.videoId(query) }
    val isUrl = query.contains("://")
    var catalog by remember(query) { mutableStateOf(SearchResponse()) }
    var catalogLoading by remember(query, attempt) { mutableStateOf(!isUrl) }
    var catalogFailed by remember(query, attempt) { mutableStateOf(false) }
    LaunchedEffect(tracks) {
        if (tracks.isNotEmpty()) {
            delay(800)
            try { api.matchRecordings(tracks.map { it.id }) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Optional background catalogue match */ }
        }
    }
    LaunchedEffect(query, attempt) {
        if (isUrl) return@LaunchedEffect
        delay(ui.searchDelayMs.toLong())
        try {
            if (attempt == 0) listening.search(query)
            catalog = api.search(query)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            catalogFailed = true
        } finally {
            catalogLoading = false
        }
    }
    LaunchedEffect(query, attempt) {
        if (query.length < 2 || isUrl && link == null) return@LaunchedEffect
        if (link == null) delay(ui.externalDelayMs.toLong())
        try {
            tracks = YouTubeSource.search(query)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }
    val songs = remember(tracks, downloads) {
        tracks.map { track -> downloads["yt:${track.id}"]?.song ?: track.asSong() }
    }
    val results = remember(catalog, songs) { mergeSearch(catalog.songs, songs) }
    val videoIndices = remember(tracks) { tracks.mapIndexed { i, track -> track.id to i }.toMap() }
    // Resolve once in Media3, at the selected quality, after the user presses Play.
    val resolving by remember(player) {
        player.state.map { if (it.isBuffering) it.current?.youtubeId else null }.distinctUntilChanged()
    }.collectAsState(initial = null)
    // Every engagement feeds the recent-search history the TasteMaker learns from.
    val recent = LocalGrooveContainer.current.recent
    fun engage(song: Song) {
        listening.search(query, song)
        recent.recordSong(song)
        recent.recordQuery(query)
    }
    fun play(index: Int) {
        val song = songs[index]
        engage(song)
        val local = catalog.songs.firstOrNull { sameRecording(song, it) }
        when {
            song.id in downloads -> player.playSong(song, results.filter { it.id in downloads })
            local != null -> player.playSong(local, results.filterNot { it.id == song.id })
            else -> player.playSong(song, results)
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
        if (catalog.artists.isNotEmpty()) {
            item(key = "artists") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(catalog.artists, key = { it.id }) { artist ->
                        Box(Modifier.clickable {
                            listening.search(query, artist = artist.id)
                            recent.recordQuery(query)
                            val matches = catalog.songs.filter { it.primaryArtist.id == artist.id }
                            if (matches.isNotEmpty()) player.play(matches)
                            else Toast.makeText(context, "No tracks found", Toast.LENGTH_SHORT).show()
                        }) { ArtistResult(artist) } }
                }
            }
        }
        items(results, key = { "song:${it.id}" }) { native ->
            val index = videoIndices[native.youtubeId]
            if (index == null) {
                SongRow(song = native, onClick = {
                    engage(native)
                    player.playSong(native, if (native.id in downloads) results.filter { it.id in downloads } else results)
                }, onMessage = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() })
            } else {
                val song = tracks[index]
                val saved = native.id in downloads
                val progress = downloadProgress(native.id)
                var menu by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().clickable { play(index) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    SongArtwork(native, Modifier.size(56.dp), RoundedCornerShape(14.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(native.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall)
                        Text(listOf(native.primaryArtist.name, song.duration, "YouTube").filter { it.isNotBlank() }.joinToString(" · "),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (resolving == song.id) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        GrooveLoading(Modifier.size(22.dp))
                    } else IconButton(onClick = {
                        when {
                            saved -> { engage(native); play(index) }
                            progress != null -> store.cancel(native.id)
                            else -> { engage(native); store.download(native) }
                        }
                    }) {
                        Icon(when {
                            saved -> Icons.Rounded.DownloadDone
                            progress != null -> Icons.Rounded.Cancel
                            else -> Icons.Rounded.Download
                        }, when {
                            saved -> "Play offline"
                            progress != null -> "Cancel download"
                            else -> "Download for offline playback"
                        }, tint = MaterialTheme.colorScheme.primary)
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Track options") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Play next") }, onClick = {
                                menu = false; engage(native); player.playNext(native)
                            })
                            DropdownMenuItem(text = { Text("Add to queue") }, onClick = {
                                menu = false; engage(native); player.addToQueue(native)
                            })
                            if (saved) DropdownMenuItem(text = { Text("Remove download") },
                                onClick = { menu = false; store.remove(native.id) })
                        }
                    }
                }
            }
        }
        if (loading || catalogLoading) {
            item { Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                GrooveLoading(Modifier.size(28.dp))
            } }
        } else if (isUrl && link == null) {
            item { Text("Paste a YouTube video link or search by song name.") }
        } else if (catalogFailed || failed) {
            item {
                Text(if (results.isEmpty()) "Search is unavailable right now." else "Some results couldn’t load.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { attempt++ }) { Text("Retry") }
            }
        } else if (results.isEmpty() && catalog.artists.isEmpty()) {
            item { Text("No matches for “$query”. Try another spelling.") }
        }
    }
}

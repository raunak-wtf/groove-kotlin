package com.groove.music.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.groove.music.data.*
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.SongRow

@Composable
internal fun OfflineMusic(page: String) {
    val app = LocalGrooveContainer.current
    val files by app.downloads.downloads.collectAsState()
    val all = remember(files) { files.values.sortedByDescending { it.downloadedAt }.map { it.song } }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf("all") }
    val shelves by produceState<List<Shelf>>(emptyList(), files, page) {
        if (page == "Library") value = app.session.localShelves(files, app.json)
    }
    val active = shelves.find { it.key == selected }
    val tracks = remember(all, active, query) { (active?.songs ?: all).matching(query) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(page, style = MaterialTheme.typography.headlineLarge)
            Text("Offline · " + all.size + " on this device", color = MaterialTheme.colorScheme.primary)
        }
        if (page == "Search") item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Search downloaded songs and artists") }, shape = MaterialTheme.shapes.large)
        }
        if (page == "Library") item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(active == null, { selected = "all" }, { Text("Downloads") }) }
                items(shelves) { group ->
                    FilterChip(active == group, { selected = group.key }, { Text(group.title) })
                }
            }
        }
        if (tracks.isEmpty()) item {
            Card(Modifier.fillMaxWidth()) {
                Text(when {
                    all.isEmpty() -> "Download music when you’re online to listen here."
                    query.isNotBlank() -> "No matching downloads"
                    else -> "No downloaded songs in this collection"
                }, Modifier.padding(24.dp))
            }
        } else {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button({ app.player.play(tracks) }) { Text("Play all") }
                    FilledTonalButton({ app.player.play(tracks.shuffled()) }) { Text("Shuffle") }
                }
            }
            itemsIndexed(tracks, key = { i, song -> "$i-" + song.id }) { i, song ->
                SongRow(song, { app.player.play(tracks, i) })
            }
        }
    }
}

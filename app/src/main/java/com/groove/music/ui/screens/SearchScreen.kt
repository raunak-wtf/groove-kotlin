package com.groove.music.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.groove.music.data.Artist
import com.groove.music.data.Song
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.EmptyState
import com.groove.music.ui.components.GrooveArtwork
import com.groove.music.ui.components.GrooveChip
import com.groove.music.ui.components.GrooveLoading
import com.groove.music.ui.components.SectionHeader
import com.groove.music.ui.components.SongCard
import com.groove.music.ui.components.SongRow
import kotlinx.coroutines.launch

private val suggestions = listOf("Arijit Singh", "Kesariya", "Romance", "Lo-fi", "Party", "Sad")

@Composable
fun SearchScreen() {
    val container = LocalGrooveContainer.current
    var query by rememberSaveable { mutableStateOf("") }
    val changeQuery: (String) -> Unit = { query = it }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
            Text(
                "Search",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = changeQuery,
                placeholder = { Text("Songs, artists, lyrics or a link…") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { changeQuery("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        when {
            query.isBlank() -> RecentSearches(changeQuery)
            else -> androidx.compose.runtime.key(query.trim()) { SearchResults(query.trim()) }
        }
    }
}

/** Blank search state: recent searches, recently played results and the TasteMaker picks. */
@Composable
private fun RecentSearches(changeQuery: (String) -> Unit) {
    val container = LocalGrooveContainer.current
    val player = container.player
    val recent = container.recent
    val scope = rememberCoroutineScope()
    val queries by recent.queries.collectAsState()
    val recentSongs by recent.songs.collectAsState()
    var taste by remember { mutableStateOf<List<Song>?>(null) }
    var tasteFailed by remember { mutableStateOf(false) }
    val hasHistory = queries.isNotEmpty() || recentSongs.isNotEmpty()

    fun loadTaste(force: Boolean = false) {
        scope.launch {
            taste = null
            tasteFailed = false
            runCatching { container.taste.picks(force) }
                .onSuccess { taste = it }
                .onFailure { tasteFailed = true }
        }
    }

    LaunchedEffect(hasHistory) {
        if (hasHistory) loadTaste() else taste = emptyList()
    }

    if (!hasHistory) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            SuggestionChips(changeQuery)
            Spacer(Modifier.height(18.dp))
            EmptyState(
                title = "Find your next favorite",
                subtitle = "Search by song title, artist or even a lyric line.",
                icon = Icons.Rounded.Search,
            )
        }
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
    ) {
        if (queries.isNotEmpty()) {
            SectionHeader("Recent searches", action = {
                TextButton(onClick = { recent.clear() }) { Text("Clear") }
            })
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(queries, key = { it.query.lowercase() }) { entry ->
                    Surface(
                        onClick = { changeQuery(entry.query) },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 12.dp),
                        ) {
                            Icon(
                                Icons.Rounded.History,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                entry.query,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 180.dp),
                            )
                            IconButton(
                                onClick = { recent.removeQuery(entry.query) },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove ${entry.query}",
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (recentSongs.isNotEmpty()) {
            SectionHeader("Recently searched", subtitle = "Songs you picked from search")
            recentSongs.take(8).forEach { entry ->
                SongRow(
                    song = entry.song,
                    onClick = {
                        recent.recordSong(entry.song)
                        player.playSong(entry.song, recentSongs.map { it.song })
                    },
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
            }
        }

        SectionHeader(
            "Taste maker",
            subtitle = "Picks from your recent searches",
            action = {
                Row {
                    val picks = taste.orEmpty()
                    if (picks.isNotEmpty()) {
                        IconButton(onClick = { player.play(picks, 0) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play taste maker")
                        }
                        IconButton(onClick = { player.play(picks.shuffled(), 0) }) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle taste maker")
                        }
                    }
                    IconButton(onClick = { loadTaste(force = true) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh taste maker")
                    }
                }
            },
        )
        val picks = taste
        when {
            picks == null -> Row(
                Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GrooveLoading(Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    if (tasteFailed) "Couldn’t load picks." else "Reading your taste…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (tasteFailed) {
                    TextButton(onClick = { loadTaste(force = true) }) { Text("Retry") }
                }
            }
            picks.isEmpty() -> Text(
                "Search and play a few more songs — Groove learns from what you search.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
            )
            else -> LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(picks, key = { it.id }) { song ->
                    SongCard(song = song, onClick = { player.playSong(song, picks) }, modifier = Modifier.width(150.dp))
                }
            }
        }

        SuggestionChips(changeQuery)
    }
}

@Composable
private fun SuggestionChips(changeQuery: (String) -> Unit) {
    Text(
        "Try searching for",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth(),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(suggestions) { suggestion ->
            GrooveChip(
                selected = false,
                onClick = { changeQuery(suggestion) },
                label = { Text(suggestion) },
            )
        }
    }
}

@Composable
internal fun ArtistResult(artist: Artist) {
    Column(
        modifier = Modifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GrooveArtwork(
            fileId = artist.avatarFileId,
            modifier = Modifier.size(78.dp),
            shape = CircleShape,
            contentDescription = artist.name,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            artist.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

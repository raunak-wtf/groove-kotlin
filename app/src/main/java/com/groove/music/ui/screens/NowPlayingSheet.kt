package com.groove.music.ui.screens

import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.OutlinedTextField
import com.groove.music.playback.queueIndices
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.groove.music.AppContainer
import com.groove.music.ui.LocalOffline
import com.groove.music.ui.LocalUiOptions
import com.groove.music.ui.QuickCreate
import com.groove.music.data.YouTubeQuality
import com.groove.music.data.LyricsCache
import com.groove.music.data.LyricsParser
import com.groove.music.data.LyricsResponse
import com.groove.music.data.Song
import com.groove.music.playback.PlayerController
import com.groove.music.playback.PlayerUiState
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.EmptyState
import com.groove.music.ui.components.SongArtwork
import com.groove.music.ui.components.downloadProgress
import com.groove.music.ui.components.GrooveLoading
import com.groove.music.ui.components.MiniPlayer
import com.groove.music.ui.components.PlayPauseButton
import com.groove.music.ui.components.PlaybackTimeline
import com.groove.music.ui.theme.GrooveCream
import com.groove.music.ui.theme.GroovePanel
import com.groove.music.ui.theme.rememberArtworkAccent
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(initialPage: String, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    val container = LocalGrooveContainer.current
    val player = container.player
    val state by player.state.collectAsStateWithLifecycle()
    val song = state.current
    if (song == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val dynamicColor by container.settings.dynamicColor.collectAsState()
    val accent = rememberArtworkAccent(song, dynamicColor) ?: MaterialTheme.colorScheme.secondary
    var view by rememberSaveable { mutableStateOf(initialPage) }
    val offline = LocalOffline.current
    LaunchedEffect(song.id, offline) { if ((song.youtubeId != null || offline && LyricsCache.get(song.id) == null) && view == "lyrics") view = "player" }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        dragHandle = null,
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = 0.42f).compositeOver(GroovePanel),
                            MaterialTheme.colorScheme.surface,
                            Color(0xFF181436),
                        ),
                    ),
                ),
        ) {
            Column(Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .align(Alignment.CenterHorizontally)
                        .width(38.dp)
                        .height(4.dp)
                        .background(
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                            RoundedCornerShape(99.dp),
                        ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = {
                        if (view == "player") onDismiss() else view = "player"
                    }) {
                        Icon(
                            if (view == "player") Icons.Rounded.KeyboardArrowDown
                            else Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (view == "player") "Close player" else "Back to player",
                        )
                    }
                    Text(
                        when (view) {
                            "lyrics" -> "LYRICS"
                            "queue" -> "QUEUE"
                            else -> "NOW PLAYING"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 2.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    val actions = LocalUiOptions.current.quickCreate
                    if (!LocalOffline.current && actions.isNotEmpty()) {
                        QuickCreate(actions, inPlayer = true, open = onCreated)
                    }
                    ListeningMenu(song, player) { view = "queue" }
                }
                Box(Modifier.weight(1f)) {
                    when (view) {
                        "lyrics" -> LyricsView(container, song, state.positionMs, GrooveCream) { player.seekTo(it) }
                        "queue" -> QueueView(state, player)
                        else -> PlayerView(container, player, state, song, accent) { view = it }
                    }
                }
                if (view != "player") MiniPlayer(onExpand = { view = "player" })
            }
        }
    }
}

@Composable
private fun PlayerView(
    container: AppContainer,
    player: PlayerController,
    state: PlayerUiState,
    song: Song,
    accent: Color,
    onView: (String) -> Unit,
) {
    val downloads by container.downloads.downloads.collectAsState()
    val saved = downloads[song.id]
    val downloaded = saved != null
    val quality by container.settings.youtubeQuality.collectAsState()
    val downloadProgress = downloadProgress(song.id)
    val jam by player.jam.collectAsState()
    var seekHint by remember(song.id) { mutableStateOf("") }
    LaunchedEffect(seekHint) {
        if (seekHint.isNotBlank()) {
            kotlinx.coroutines.delay(650)
            seekHint = ""
        }
    }
    var liked by remember(song.id, song.liked) { mutableStateOf(song.liked) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val edge = minOf(maxWidth - 48.dp, (maxHeight * .46f).coerceAtLeast(138.dp), 380.dp).coerceAtLeast(1.dp)
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight).padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val shape = RoundedCornerShape(24.dp)
            Box(Modifier.size(edge).pointerInput(song.id, jam, state.durationMs) {
                if (jam == null && state.durationMs > 0) detectTapGestures(onDoubleTap = { tap ->
                    val forward = tap.x >= size.width / 2f
                    if (player.skipSeconds(if (forward) 10 else -10)) {
                        seekHint = if (forward) "+10 s" else "−10 s"
                    }
                })
            }, contentAlignment = Alignment.Center) {
                androidx.compose.animation.Crossfade(song.id, label = "Playing artwork") { id ->
                    val cover = remember(id) { song }
                    SongArtwork(cover, Modifier.size(edge).shadow(20.dp, shape, ambientColor = accent, spotColor = accent),
                        shape, cover.title)
                }
                if (seekHint.isNotEmpty()) Surface(shape = RoundedCornerShape(32.dp),
                    color = Color.Black.copy(alpha = .7f)) {
                    Text(seekHint, Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.titleLarge, color = Color.White)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song.primaryArtist.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!LocalOffline.current) IconButton(onClick = {
                    val target = !liked
                    liked = target
                    player.toggleLike(song.copy(liked = !target))
                }) {
                    Icon(
                        if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (liked) "Unlike" else "Like",
                        tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            if (saved != null && song.youtubeId != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(saved.bitrate?.let { "Saved · ${it / 1000} kbps" } ?: "Saved offline",
                        style = MaterialTheme.typography.labelMedium)
                    if (!LocalOffline.current && quality == YouTubeQuality.HIGH && saved.requestedQuality != quality.name &&
                        downloadProgress == null) {
                        TextButton(onClick = { container.downloads.download(song, upgrade = true) }) {
                            Text("Re-download in High")
                        }
                    }
                }
            }
            PlaybackTimeline(state) { player.seekTo(it) }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { player.toggleShuffle() }) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { player.previous() }) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                PlayPauseButton(
                    playing = state.isPlaying,
                    buffering = state.isBuffering,
                    onClick = { player.togglePlayPause() },
                    size = 72.dp,
                )
                IconButton(onClick = { player.next() }) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = { player.cycleRepeat() }) {
                    Icon(
                        if (state.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne
                        else Icons.Rounded.Repeat,
                        contentDescription = "Repeat",
                        tint = if (state.repeatMode != androidx.media3.common.Player.REPEAT_MODE_OFF)
                            MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .17f),
                    RoundedCornerShape(36.dp)).padding(vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (song.youtubeId == null && (!LocalOffline.current || LyricsCache.get(song.id) != null)) ActionItem(Icons.Rounded.Subtitles, "Lyrics") { onView("lyrics") }
                ActionItem(Icons.AutoMirrored.Rounded.QueueMusic, "Queue") { onView("queue") }
                if (!LocalOffline.current) ActionItem(
                    icon = when {
                        downloaded -> Icons.Rounded.DownloadDone
                        downloadProgress != null -> Icons.Rounded.Download
                        else -> Icons.Rounded.Download
                    },
                    label = when {
                        downloadProgress == 0 -> "Queued"
                        downloadProgress == -1 -> "Saving"
                        downloadProgress != null -> "$downloadProgress%"
                        downloaded -> "Saved"
                        else -> "Download"
                    },
                    active = downloaded || downloadProgress != null,
                ) {
                    when {
                        downloadProgress != null -> container.downloads.cancel(song.id)
                        downloaded -> container.downloads.remove(song.id)
                        else -> container.downloads.download(song)
                    }
                }
                ActionItem(Icons.Rounded.Speed, String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales[0], "%.2f×", state.speed)) {
                    val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
                    val index = speeds.indexOfFirst { kotlin.math.abs(it - state.speed) < 0.01f }
                    player.setSpeed(speeds[(index + 1).mod(speeds.size)])
                }
            }
        }
    }
}

@Composable
private fun RowScope.ActionItem(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, textAlign = TextAlign.Center)
    }
}

@Composable
private fun LyricsView(
    container: AppContainer,
    song: Song,
    positionMs: Long,
    accent: Color,
    onSeek: (Long) -> Unit,
) {
    var data by remember(song.id) { mutableStateOf<LyricsResponse?>(LyricsCache.get(song.id)) }
    var loading by remember(song.id) { mutableStateOf(data == null) }
    var error by remember(song.id) { mutableStateOf<String?>(null) }
    var delaySec by remember(song.id) { mutableStateOf(0f) }
    var retry by remember { mutableStateOf(0) }

    LaunchedEffect(song.id, retry) {
        if (data != null) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        runCatching { container.api.lyrics(song.id) }
            .onSuccess {
                LyricsCache.put(song.id, it)
                data = it
            }
            .onFailure { error = it.message ?: "Couldn’t load lyrics" }
        loading = false
    }

    val raw = data?.lyrics
    val lines = remember(raw) { raw?.let { LyricsParser.parse(it) } ?: emptyList() }
    val synced = lines.lastOrNull()?.time != null
    val pos = positionMs / 1000.0 - delaySec
    val active = remember(lines, pos, synced) {
        if (synced) LyricsParser.activeLineIndex(lines, pos) else -1
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    LaunchedEffect(active, synced) {
        if (synced && active >= 0) {
            listState.animateScrollToItem(active, scrollOffset = -with(density) { 190.dp.roundToPx() })
        }
    }

    when {
        loading && data == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GrooveLoading(Modifier.size(42.dp))
        }
        error != null && data == null -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            EmptyState(
                title = "Lyrics didn’t load",
                subtitle = error ?: "Try again in a moment.",
                icon = Icons.Rounded.Subtitles,
            )
            TextButton(onClick = { retry++ }) { Text("Retry") }
        }
        raw.isNullOrBlank() -> EmptyState(
            title = "No lyrics for this one yet",
            subtitle = "No matching lyrics are available for this recording.",
            icon = Icons.Rounded.Subtitles,
        )
        else -> Column(Modifier.fillMaxSize()) {
            if (synced) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    TextButton(onClick = { delaySec = (delaySec - 0.25f).coerceIn(-30f, 30f) }) {
                        Text("−0.25s")
                    }
                    Text(
                        if (delaySec == 0f) "Synced" else "${if (delaySec > 0) "+" else ""}${String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales[0], "%.2f", delaySec)}s",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { delaySec = (delaySec + 0.25f).coerceIn(-30f, 30f) }) {
                        Text("+0.25s")
                    }
                    if (delaySec != 0f) {
                        TextButton(onClick = { delaySec = 0f }) { Text("Reset") }
                    }
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 120.dp),
            ) {
                itemsIndexed(lines) { index, line ->
                    val isActive = index == active
                    val isPast = synced && active >= 0 && index < active
                    val nextTime = lines.getOrNull(index + 1)?.time
                    val baseColor = when {
                        isActive -> MaterialTheme.colorScheme.onSurface
                        isPast -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        synced -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                    }
                    val text = if (isActive && synced && line.words.isNotEmpty()) {
                        val unsung = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        buildAnnotatedString {
                            line.words.forEachIndexed { wordIndex, word ->
                                val end = line.words.getOrNull(wordIndex + 1)?.time
                                    ?: nextTime
                                    ?: (word.time + 0.5)
                                val fill = ((pos - word.time) / max(0.12, end - word.time))
                                    .coerceIn(0.0, 1.0)
                                    .toFloat()
                                withStyle(SpanStyle(color = lerp(unsung, accent, fill))) {
                                    append(word.text)
                                }
                            }
                        }
                    } else {
                        null
                    }
                    val content = text ?: buildAnnotatedString { append(line.text.ifEmpty { "♪" }) }
                    Text(
                        text = content,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = if (isActive && synced) 26.sp else 22.sp,
                            lineHeight = if (isActive && synced) 36.sp else 31.sp,
                            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Bold,
                        ),
                        color = baseColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = synced && line.time != null) {
                                if (line.time != null) onSeek(((line.time + delaySec) * 1000).toLong())
                            }
                            .padding(vertical = 7.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueView(
    state: PlayerUiState,
    player: PlayerController,
) {
    if (state.queue.isEmpty()) {
        EmptyState(
            title = "The queue is empty",
            subtitle = "Play a song or add tracks to build your queue.",
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
        )
        return
    }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.currentIndex)
    val jam by player.jam.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var removed by remember(jam, state.current?.id) { mutableStateOf(emptyList<Song>()) }
    val indices = remember(state.queue, query) { queueIndices(state.queue, query) }
    LaunchedEffect(query) {
        if (indices.isNotEmpty()) list.scrollToItem(if (query.isBlank()) state.currentIndex else 0)
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (searching) {
                OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.weight(1f),
                    singleLine = true, shape = RoundedCornerShape(24.dp),
                    placeholder = { Text("Song or artist") },
                    trailingIcon = { IconButton(onClick = { query = ""; searching = false }) {
                        Icon(Icons.Rounded.Close, "Close search")
                    } })
            } else {
                Text("${state.currentIndex + 1} of ${state.queue.size}", Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge)
                if (removed.isNotEmpty() && player.canUndoClear()) {
                    TextButton(onClick = { player.undoClear(removed); removed = emptyList() }) { Text("Undo") }
                } else if (jam == null && !state.shuffle && state.currentIndex < state.queue.lastIndex) {
                    TextButton(onClick = { removed = player.clearUpcoming() }) { Text("Clear upcoming") }
                }
                IconButton(onClick = { scope.launch { list.animateScrollToItem(state.currentIndex) } }) {
                    Icon(Icons.Rounded.MyLocation, "Jump to playing song")
                }
                IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, "Search queue") }
            }
        }
        if (indices.isEmpty()) Text("No matching tracks", Modifier.padding(24.dp))
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(indices, key = { _, index -> "${state.queue[index].id}:$index" }) { _, index ->
                val song = state.queue[index]
                val isCurrent = index == state.currentIndex
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { player.seekToQueueIndex(index) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SongArtwork(
                            song = song,
                            modifier = Modifier.size(44.dp),
                            shape = RoundedCornerShape(13.dp),
                            contentDescription = song.title,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                song.primaryArtist.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!isCurrent) {
                            IconButton(
                                enabled = index > 0,
                                onClick = { player.move(index, index - 1) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up")
                            }
                            IconButton(
                                enabled = index < state.queue.lastIndex,
                                onClick = { player.move(index, index + 1) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down")
                            }
                        }
                        IconButton(
                            onClick = { player.removeAt(index) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove from queue")
                        }
                    }
                }
            }
        }
    }
}

package com.groove.music.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.groove.music.ui.LocalOffline
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.groove.music.data.PlaylistSummary
import com.groove.music.data.Song
import com.groove.music.playback.PlayerUiState
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.theme.*
import com.groove.music.ui.theme.rememberArtworkAccent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Same 100-unit artwork mask as the web spotlight. */
val FlowerShape: Shape = object : Shape {
    private val bloom = PathParser().parsePathString(
        "M50 7Q63 -8 72 12Q92 7 90 29Q109 36 95 51Q108 68 89 74Q91 94 70 90Q61 108 49 94Q34 108 27 89Q7 93 10 72Q-9 64 6 50Q-9 35 11 28Q7 8 29 11Q37 -7 50 7Z"
    ).toPath()
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path().apply {
            addPath(bloom)
            transform(Matrix().apply { scale(size.width / 100f, size.height / 100f) })
        }
        return Outline.Generic(path)
    }
}

@Composable
fun GrooveArtwork(
    fileId: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val container = LocalGrooveContainer.current
    val url = container.api.mediaUrl(fileId)
    val context = LocalContext.current
    val offline = LocalOffline.current
    var failed by remember(url, offline) { mutableStateOf(false) }
    if (url == null || failed) {
        Box(
            modifier = modifier
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(28.dp),
            )
        }
    } else {
        AsyncImage(
            model = remember(context, url, offline) {
                ImageRequest.Builder(context).data(url).crossfade(true).apply {
                    if (offline) networkCachePolicy(coil3.request.CachePolicy.DISABLED)
                }.build()
            },
            onError = { failed = true },
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier.clip(shape),
        )
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

fun formatSeconds(sec: Double): String = formatDuration((sec * 1000).toLong())

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GrooveLoading(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    LoadingIndicator(modifier = modifier, color = color)
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (action != null) action()
    }
}

@Composable
fun SongCard(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    playing: Boolean = false,
) {
    Column(
        modifier = modifier
            .width(156.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box {
            SongArtwork(
                song = song,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                shape = RoundedCornerShape(22.dp),
                contentDescription = song.title,
            )
            Surface(
                shape = CircleShape,
                color = (accent ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.92f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play ${song.title}",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            song.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            song.primaryArtist.name,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
    onRemove: (() -> Unit)? = null,
    removeLabel: String = "Remove",
    onMessage: (String) -> Unit = {},
) {
    val container = LocalGrooveContainer.current
    val player = container.player
    val scope = rememberCoroutineScope()
    val downloads by container.downloads.downloads.collectAsState()
    var liked by remember(song.id, song.liked) { mutableStateOf(song.liked) }
    var menu by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    val downloaded = downloads.containsKey(song.id)
    val downloadProgress = downloadProgress(song.id)
    val isCurrent by remember(player, song.id) {
        player.state.map { it.current?.id == song.id }.distinctUntilChanged()
    }.collectAsState(initial = false)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Text(
                (index + 1).toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(26.dp),
            )
        }
        Box {
            SongArtwork(
                song = song,
                modifier = Modifier.size(52.dp),
                shape = RoundedCornerShape(16.dp),
                contentDescription = song.title,
            )
            if (isCurrent) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.BottomEnd).size(16.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(10.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                song.primaryArtist.name,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (downloadProgress != null) {
            Text(
                when (downloadProgress) { 0 -> "Queued"; -1 -> "Saving"; else -> "$downloadProgress%" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        } else if (downloaded) {
            Icon(
                Icons.Rounded.DownloadDone,
                contentDescription = "Downloaded",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            formatSeconds(song.durationSec),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More options for ${song.title}")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Play next") },
                    leadingIcon = { Icon(Icons.Rounded.AddToQueue, null) },
                    onClick = {
                        menu = false
                        player.playNext(song)
                        onMessage("Playing next")
                    },
                )
                DropdownMenuItem(
                    text = { Text("Add to queue") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                    onClick = {
                        menu = false
                        player.addToQueue(song)
                        onMessage("Added to queue")
                    },
                )
                if (!LocalOffline.current) DropdownMenuItem(
                    text = { Text(if (liked) "Unlike" else "Like") },
                    leadingIcon = {
                        Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null)
                    },
                    onClick = {
                        menu = false
                        val target = !liked
                        liked = target
                        if (isCurrent) {
                            player.toggleLike(song.copy(liked = !target))
                        } else {
                            scope.launch {
                                runCatching { container.api.like(song, target) }
                                    .onFailure {
                                        liked = !target
                                        onMessage("Couldn’t update your library")
                                    }
                            }
                        }
                    },
                )
                if (!LocalOffline.current) DropdownMenuItem(
                    text = {
                        Text(
                            when {
                                downloaded -> "Remove download"
                                downloadProgress != null -> "Cancel download"
                                else -> "Download for offline"
                            },
                        )
                    },
                    leadingIcon = {
                        Icon(
                            when {
                                downloaded -> Icons.Rounded.Delete
                                downloadProgress != null -> Icons.Rounded.RemoveCircleOutline
                                else -> Icons.Rounded.Download
                            },
                            null,
                        )
                    },
                    onClick = {
                        menu = false
                        when {
                            downloaded -> {
                                container.downloads.remove(song.id)
                                onMessage("Download removed")
                            }
                            downloadProgress != null -> {
                                container.downloads.cancel(song.id)
                                onMessage("Download cancelled")
                            }
                            else -> {
                                container.downloads.download(song)
                                onMessage("Downloading ${song.title}")
                            }
                        }
                    },
                )
                if (!LocalOffline.current) DropdownMenuItem(
                    text = { Text("Add to playlist") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                    onClick = {
                        menu = false
                        picker = true
                    },
                )
                if (onRemove != null) {
                    DropdownMenuItem(
                        text = { Text(removeLabel) },
                        leadingIcon = { Icon(Icons.Rounded.RemoveCircleOutline, null) },
                        onClick = {
                            menu = false
                            onRemove()
                        },
                    )
                }
            }
        }
    }
    if (picker) {
        AddToPlaylistDialog(song = song, onDismiss = { picker = false }, onMessage = onMessage)
    }
}

@Composable
fun AddToPlaylistDialog(
    song: Song,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val container = LocalGrooveContainer.current
    val scope = rememberCoroutineScope()
    var playlists by remember { mutableStateOf<List<PlaylistSummary>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var savingId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { container.api.playlists() }
            .onSuccess { playlists = it }
            .onFailure {
                error = it.message ?: "Couldn’t load playlists"
                playlists = emptyList()
            }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            when {
                error != null -> Text(error!!)
                playlists == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    GrooveLoading()
                }
                playlists!!.isEmpty() -> Text("No playlists yet. Create one from the Library tab first.")
                else -> LazyColumn(Modifier.height(280.dp)) {
                    items(playlists!!, key = { it.id }) { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = savingId == null) {
                                    savingId = playlist.id
                                    scope.launch {
                                        runCatching { container.api.addToPlaylist(playlist.id, song) }
                                            .onSuccess {
                                                onMessage("Added to ${playlist.name}")
                                                onDismiss()
                                            }
                                            .onFailure {
                                                error = it.message ?: "Couldn’t add to playlist"
                                                savingId = null
                                            }
                                    }
                                }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.LibraryMusic, null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(playlist.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${playlist.songCount} songs",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (savingId == playlist.id) {
                                GrooveLoading(Modifier.size(20.dp))
                            } else {
                                Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PlaybackTimeline(state: PlayerUiState, compact: Boolean = false, onSeek: (Long) -> Unit) {
    val song = state.current ?: return
    val duration = state.durationMs.takeIf { it > 0 } ?: song.durationMs
    key(song.id) {
        var preview by remember { mutableStateOf<Float?>(null) }
        val progress = preview ?: (state.positionMs.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(formatDuration((progress * duration).toLong()), style = MaterialTheme.typography.labelSmall)
            Slider(
                state = remember { SliderState(progress) }.apply { value = progress },
                enabled = duration > 0,
                onValueChange = { preview = it },
                onValueChangeFinished = {
                    preview?.let { onSeek((duration * it).toLong()) }
                    preview = null
                },
                modifier = Modifier.weight(1f).height(if (compact) 30.dp else 44.dp),
                thumb = {
                    Box(Modifier.width(4.dp).height(if (compact) 18.dp else 24.dp)
                        .background(GrooveCream, CircleShape))
                },
                track = {
                    PlaybackWave(progress, state.isPlaying && !state.isBuffering && preview == null)
                },
            )
            Text(formatDuration(duration), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun PlayPauseButton(
    playing: Boolean,
    buffering: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 62.dp,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(androidx.compose.animation.core.animateDpAsState(
            if (playing) size * .33f else size * .5f).value),
        color = container,
        contentColor = content,
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (buffering) {
                GrooveLoading(modifier = Modifier.size(size * 0.45f), color = content)
            } else {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playing) "Pause" else "Play",
                    modifier = Modifier.size(size * 0.55f),
                )
            }
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.MusicNote,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = FlowerShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(84.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MiniPlayer(onExpand: () -> Unit, onQueue: (() -> Unit)? = null) {
    val ui = com.groove.music.ui.LocalUiOptions.current
    val container = LocalGrooveContainer.current
    val player = container.player
    val state by player.state.collectAsStateWithLifecycle()
    val dynamic by container.settings.dynamicColor.collectAsState()
    val current = state.current ?: return
    val tint = rememberArtworkAccent(current, dynamic) ?: GroovePrimary
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = GrooveDeep,
        contentColor = GrooveSoftWhite,
        border = BorderStroke(1.dp, GrooveLilac.copy(alpha = .24f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = ui.miniGap.dp),
    ) {
        Column(Modifier.background(Brush.horizontalGradient(listOf(tint.copy(alpha = .28f), Color.Transparent)))
            .padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 2.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val showPrevious = maxWidth >= ui.previousFrom.dp
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(onClick = onExpand), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.animation.Crossfade(current.id, label = "Mini cover") { id ->
                            val cover = remember(id) { current }
                            SongArtwork(cover, Modifier.size(ui.miniCover.dp), CircleShape)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(current.title, style = MaterialTheme.typography.titleSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(current.primaryArtist.name, style = MaterialTheme.typography.bodySmall,
                                color = GrooveMidGrey, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (showPrevious) IconButton(onClick = { player.previous() }) {
                        Icon(Icons.Rounded.SkipPrevious, "Previous track")
                    }
                    PlayPauseButton(state.isPlaying, state.isBuffering, { player.togglePlayPause() }, size = 42.dp)
                    IconButton(onClick = { player.next() }) { Icon(Icons.Rounded.SkipNext, "Next track") }
                    if (onQueue != null) IconButton(onClick = onQueue) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Open queue") }
                }
            }
            PlaybackTimeline(state, compact = true) { player.seekTo(it) }
        }
    }
}

@Composable
fun GrooveChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
               leadingIcon: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected, onClick = onClick, label = label, leadingIcon = leadingIcon,
        shape = CircleShape, border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surface, labelColor = colors.onSurface,
            selectedContainerColor = colors.primary, selectedLabelColor = colors.onPrimary,
            selectedLeadingIconColor = colors.onPrimary,
        ),
    )
}

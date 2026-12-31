package com.groove.music.ui.screens

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.groove.music.data.Artist
import com.groove.music.data.HomeFeedBundle
import com.groove.music.data.HomeMix
import com.groove.music.data.Song
import com.groove.music.data.YouTubeChip
import com.groove.music.data.YouTubeHomeFeed
import com.groove.music.playback.PlayerUiState
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.EmptyState
import com.groove.music.ui.components.GrooveArtwork
import com.groove.music.ui.components.GrooveChip
import com.groove.music.ui.components.GrooveLoading
import com.groove.music.ui.components.SectionHeader
import com.groove.music.ui.components.SongArtwork
import com.groove.music.ui.components.SongRow
import com.groove.music.ui.theme.GrooveCream
import com.groove.music.ui.theme.GrooveDeep
import com.groove.music.ui.theme.GrooveInk
import com.groove.music.ui.theme.GroovePrimary
import com.groove.music.ui.theme.GrooveSoftWhite
import com.groove.music.ui.theme.rememberArtworkAccent
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private val baseViews = listOf("For you", "Mixes", "YouTube", "Groove")

internal data class HomePlayback(val currentId: String?, val playing: Boolean)
internal fun PlayerUiState.homePlayback() = HomePlayback(current?.id, isPlaying)
private val LocalHomePlayback = compositionLocalOf { HomePlayback(null, false) }

@Composable
fun HomeScreen() {
    // One lifecycle-aware collector for the entire feed. Progress ticks don't
    // need to wake two collectors per visible song or rebuild the shelves.
    val player = LocalGrooveContainer.current.player
    val playback by remember(player) {
        player.state.map { it.homePlayback() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = HomePlayback(null, false))
    CompositionLocalProvider(LocalHomePlayback provides playback) {
        HomeContents()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeContents() {
    val container = LocalGrooveContainer.current
    val session by container.session.session.collectAsState()
    val ui = com.groove.music.ui.LocalUiOptions.current
    var bundle by remember { mutableStateOf<HomeFeedBundle?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var view by rememberSaveable { mutableStateOf("For you") }
    var selectedChip by remember { mutableStateOf<YouTubeChip?>(null) }
    var chipFeed by remember { mutableStateOf<YouTubeHomeFeed?>(null) }
    var chipLoading by remember { mutableStateOf(false) }
    var selectedMix by remember { mutableStateOf<HomeMix?>(null) }
    var taste by remember { mutableStateOf(emptyList<Song>()) }

    var request by remember { mutableStateOf(0) }
    fun refresh() {
        if (refreshing) return
        refreshing = true
        request++
    }

    LaunchedEffect(session?.token, request) {
        try {
            container.home.load(Calendar.getInstance().get(Calendar.HOUR_OF_DAY), force = request > 0) { updated ->
                bundle = updated
                loading = false
                error = null
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            error = if (bundle == null) "Couldn’t load music. Check your connection."
                else "Couldn’t refresh. Showing saved music."
        } finally {
            loading = false
            refreshing = false
        }
    }

    LaunchedEffect(session?.token) {
        // Reading the search history and ranking the candidates can be expensive on a cold start.
        taste = withContext(Dispatchers.IO) {
            com.groove.music.data.optionalFeed { container.taste.picks() }.orEmpty()
        }
    }

    LaunchedEffect(selectedChip) {
        chipLoading = false
        val chip = selectedChip ?: run {
            chipFeed = null
            return@LaunchedEffect
        }
        val current = bundle?.youtube ?: return@LaunchedEffect
        val local = current.sections.filter { it.title.equals(chip.title, ignoreCase = true) }
        if (local.isNotEmpty()) {
            chipFeed = current.copy(sections = local)
            return@LaunchedEffect
        }
        chipLoading = true
        chipFeed = container.home.loadChip(chip.params) ?: current
        chipLoading = false
    }

    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = when {
        hour < 5 -> "Good night"
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        hour < 21 -> "Good evening"
        else -> "Good night"
    }
    val firstName = session?.user?.name?.substringBefore(" ")?.takeIf { it.isNotBlank() }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = ::refresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        when {
            loading && bundle == null -> HomeSkeleton()
            error != null && bundle == null -> Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { loading = true; refresh() }) { Text("Try again") }
            }
            else -> {
                val data = bundle ?: HomeFeedBundle()
                val yt = data.youtube
                val groove = data.groove
                val forYouPicks = remember(groove, yt.quickPicks, ui.quickPicks) { interleave(
                    (groove.forYou + groove.trending + groove.recentPlays).distinctBy { it.id },
                    yt.quickPicks,
                ).take(ui.quickPicks) }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 34.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        HomeHeader(
                            greeting = greeting,
                            firstName = firstName,
                            userName = session?.user?.name,
                            userImage = session?.user?.image,
                            refreshing = refreshing,
                            onRefresh = ::refresh,
                        )
                    }
                    if (error != null) item {
                        androidx.compose.material3.TextButton(onClick = ::refresh, modifier = Modifier.fillMaxWidth()) {
                            Text("Couldn’t refresh. Showing saved music · Retry")
                        }
                    }
                    item {
                        HomeChips(
                            view = view,
                            selectedChip = selectedChip,
                            youtubeChips = yt.chips,
                            onView = {
                                selectedChip = null
                                view = it
                            },
                            onChip = {
                                selectedChip = it
                                view = "YouTube"
                            },
                        )
                    }

                    val showingChip = selectedChip != null
                    val activeYouTube = chipFeed ?: yt
                    if (showingChip && chipLoading) {
                        item { Box(Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) { GrooveLoading(Modifier.size(38.dp)) } }
                    }

                    if (!showingChip && view == "For you") {
                        val spotlight = buildList {
                            addAll(groove.forYou)
                            addAll(groove.trending)
                            addAll(groove.recentPlays)
                            addAll(yt.quickPicks)
                            addAll(yt.charts)
                        }.distinctBy { it.id }.take(6)
                        if (ui.spotlight && spotlight.isNotEmpty()) item { SpotlightCarousel(spotlight) }
                        if (forYouPicks.isNotEmpty()) item {
                            SongGridSection(
                                title = "Quick picks",
                                subtitle = "Mixed from Groove and YouTube",
                                songs = forYouPicks,
                            )
                        }
                        if (taste.isNotEmpty()) item {
                            SongGridSection(
                                title = "Taste maker",
                                subtitle = "From your recent searches",
                                songs = taste,
                            )
                        }
                        if (data.mixes.isNotEmpty()) item { MixesRow(data.mixes) { selectedMix = it } }
                    }

                    if (!showingChip && view == "Mixes") {
                        item { SectionHeader("Made for you", subtitle = "Automatic playlists from your feed") }
                        if (data.mixes.isEmpty()) {
                            item { EmptyState("No mixes yet", "Play something or refresh to build your mixes.") }
                        }
                        items(data.mixes, key = { "mix-${it.id}" }) { mix ->
                            MixWideCard(mix, Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { selectedMix = mix }
                        }
                    }

                    if (showingChip && !chipLoading) {
                        activeYouTube.sections.forEach { section ->
                            item(key = "chip-section-${section.title}") {
                                SongGridSection(
                                    title = selectedChip?.title ?: section.title,
                                    subtitle = "YouTube Music",
                                    songs = section.songs,
                                )
                            }
                        }
                        if (activeYouTube.sections.isEmpty()) {
                            item { EmptyState("Nothing here yet", "Try another mood or refresh your feed.") }
                        }
                    }

                    if (!showingChip && (view == "For you" || view == "Groove")) {
                        if (groove.recentPlays.isNotEmpty()) item {
                            SongGridSection(
                                title = "Jump back in",
                                subtitle = "Pick up where you left off",
                                songs = groove.recentPlays.take(12),
                            )
                        }
                        for (shelf in ui.shelves) when (shelf) {
                            "daily" -> grooveSection("Your daily mix", groove.forYou)
                            "repeat" -> grooveSection("On repeat", groove.onRepeat)
                            "discover" -> grooveSection("Discover", groove.discover)
                            "radar" -> grooveSection("From artists you follow", groove.radar)
                            "mood" -> grooveSection("Mood", groove.mood)
                            "radio" -> grooveSection("Radio", groove.radio)
                            "trending" -> grooveSection("Trending now", groove.trending)
                            "new" -> grooveSection("New releases", groove.newReleases)
                        }
                        val artists = (groove.followingArtists + groove.discoverArtists).distinctBy { it.id }
                        if (artists.isNotEmpty()) {
                            item(key = "groove-artists") { GrooveArtistRow(artists) }
                        }
                    }

                    if (!showingChip && (view == "For you" || view == "YouTube")) {
                        if (yt.quickPicks.isNotEmpty() && view == "YouTube") item {
                            SongGridSection(
                                title = "YouTube quick picks",
                                subtitle = "Fresh picks from YouTube",
                                songs = yt.quickPicks,
                            )
                        }
                        val ytSections = if (view == "For you") yt.sections.take(5) else yt.sections
                        ytSections.forEach { section ->
                            item(key = "yt-section-${section.title}") {
                                SongGridSection(
                                    title = section.title,
                                    subtitle = "YouTube Music",
                                    songs = section.songs,
                                )
                            }
                        }
                        if (yt.charts.isNotEmpty() && yt.sections.none { it.title.contains("Trending", true) }) {
                            item(key = "yt-charts") {
                                SongGridSection(
                                    title = "Top songs · YouTube Charts",
                                    subtitle = "YouTube Music",
                                    songs = yt.charts,
                                )
                            }
                        }
                    }

                    if (bundle != null &&
                        yt.sections.isEmpty() && groove.forYou.isEmpty() && groove.trending.isEmpty() &&
                        groove.recentPlays.isEmpty() && groove.discover.isEmpty() && data.mixes.isEmpty()
                    ) {
                        item {
                            EmptyState(
                                title = "Your feed is warming up",
                                subtitle = "Play a few songs and Groove will learn what you love.",
                            )
                        }
                    }
                }
            }
        }
    }

    selectedMix?.let { mix ->
        MixDetailSheet(mix = mix, onDismiss = { selectedMix = null })
    }
}

@Composable
private fun HomeHeader(
    greeting: String,
    firstName: String?,
    userName: String?,
    userImage: String?,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    append(greeting)
                    if (firstName != null) {
                        append(", ")
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append(firstName) }
                    }
                },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                "Groove + YouTube, tuned for you",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (refreshing) {
            GrooveLoading(Modifier.size(28.dp))
        } else {
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh feed")
            }
        }
        Spacer(Modifier.width(2.dp))
        GrooveArtwork(
            fileId = userImage,
            modifier = Modifier.size(44.dp),
            shape = CircleShape,
            contentDescription = userName ?: "Profile",
        )
    }
}

@Composable
private fun HomeChips(
    view: String,
    selectedChip: YouTubeChip?,
    youtubeChips: List<YouTubeChip>,
    onView: (String) -> Unit,
    onChip: (YouTubeChip) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(baseViews, key = { "view-$it" }) { label ->
            GrooveChip(
                selected = selectedChip == null && view == label,
                onClick = { onView(label) },
                label = { Text(label) },
            )
        }
        if (view == "For you" || view == "YouTube" || selectedChip != null) {
            items(youtubeChips, key = { "yt-chip-${it.title}" }) { chip ->
                GrooveChip(
                    selected = selectedChip?.title == chip.title,
                    onClick = { onChip(chip) },
                    label = { Text(chip.title) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpotlightCarousel(songs: List<Song>) {
    val pager = rememberPagerState(pageCount = { songs.size })
    val interval = com.groove.music.ui.LocalUiOptions.current.carouselMs
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, songs.size, interval) {
        if (songs.size <= 1) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                delay(interval.toLong())
                if (!pager.isScrollInProgress) {
                    runCatching { pager.animateScrollToPage((pager.currentPage + 1).mod(songs.size)) }
                }
            }
        }
    }
    Column {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth().height(410.dp),
        ) { page ->
            SpotlightCard(songs[page], songs)
        }
        Row(
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(songs.size) { index ->
                val selected = index == pager.currentPage
                Box(
                    Modifier
                        .width(if (selected) 18.dp else 6.dp)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        ),
                )
            }
        }
    }
}

@Composable
private fun SpotlightCard(song: Song, queue: List<Song>) {
    val container = LocalGrooveContainer.current
    val dynamic by container.settings.dynamicColor.collectAsState()
    val accent = rememberArtworkAccent(song, dynamic)
    val backdrop = lerp(GroovePrimary, accent ?: GroovePrimary, 0.28f)
    val (playing, toggle) = trackControl(song, queue)
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = backdrop,
        contentColor = Color.White,
        modifier = Modifier.fillMaxWidth().height(410.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Equalizer, null, Modifier.size(16.dp), tint = GrooveCream)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (song.youtubeId != null) "YOUTUBE SPOTLIGHT" else "GROOVE SPOTLIGHT",
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.3.sp,
                    color = GrooveCream,
                )
            }
            Spacer(Modifier.height(10.dp))
            SongArtwork(
                song = song,
                modifier = Modifier.size(184.dp),
                shape = RoundedCornerShape(24.dp),
                contentDescription = song.title,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                song.title,
                style = MaterialTheme.typography.headlineSmall,
                color = GrooveSoftWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                song.primaryArtist.name,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = toggle,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(23.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GrooveCream, contentColor = GrooveInk),
                ) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(5.dp))
                    Text(if (playing) "Pause" else "Play", style = MaterialTheme.typography.titleMedium)
                }
                Surface(
                    onClick = { container.player.play(queue.shuffled(), 0) },
                    shape = CircleShape,
                    color = GrooveCream,
                    contentColor = GrooveInk,
                    modifier = Modifier.size(46.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle spotlight")
                    }
                }
            }
        }
    }
}

@Composable
private fun SongGridSection(
    title: String,
    subtitle: String?,
    songs: List<Song>,
) {
    if (songs.isEmpty()) return
    val player = LocalGrooveContainer.current.player
    val rows = if (songs.size >= 8) 4 else 2
    SectionHeader(
        title = title,
        subtitle = subtitle,
        action = {
            Row {
                IconButton(onClick = { player.play(songs, 0) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play $title")
                }
                IconButton(onClick = { player.play(songs.shuffled(), 0) }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle $title")
                }
            }
        },
    )
    LazyHorizontalGrid(
        rows = GridCells.Fixed(rows),
        modifier = Modifier.fillMaxWidth().height((rows * 64 + (rows - 1) * 6).dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(songs, key = { _, song -> song.id }) { _, song ->
            HomeListTile(song, songs, Modifier.width(304.dp).height(64.dp))
        }
    }
}

@Composable
private fun HomeListTile(song: Song, queue: List<Song>, modifier: Modifier = Modifier) {
    val (playing, toggle) = trackControl(song, queue)
    val current = LocalHomePlayback.current.currentId == song.id
    Surface(
        onClick = toggle,
        shape = RoundedCornerShape(16.dp),
        color = if (current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (current) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
        Row(
            Modifier.fillMaxSize().padding(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SongArtwork(song, Modifier.size(48.dp), RoundedCornerShape(12.dp), song.title)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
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
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play ${song.title}",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MixesRow(mixes: List<HomeMix>, onOpen: (HomeMix) -> Unit) {
    SectionHeader("Made for you", subtitle = "Automatic playlists from your feed")
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(mixes, key = { it.id }) { mix ->
            MixCard(mix, Modifier.width(148.dp)) { onOpen(mix) }
        }
    }
}

@Composable
private fun MixCard(mix: HomeMix, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            MixCover(mix.songs, Modifier.fillMaxSize())
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.BottomEnd).padding(7.dp).size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Open ${mix.title}", modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            mix.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "Auto mix · ${mix.songs.size} tracks",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MixCover(songs: List<Song>, modifier: Modifier = Modifier) {
    val covers = songs.take(4)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (row in 0 until 2) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (col in 0 until 2) {
                        val song = covers.getOrNull(row * 2 + col)
                        if (song != null) {
                            SongArtwork(
                                song = song,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = RoundedCornerShape(0.dp),
                                contentDescription = song.title,
                            )
                        } else {
                            Box(
                                Modifier.weight(1f).fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MixWideCard(mix: HomeMix, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val player = LocalGrooveContainer.current.player
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MixCover(mix.songs, Modifier.size(92.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    mix.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${mix.subtitle} · ${mix.songs.size} tracks",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = { player.play(mix.songs, 0) },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Surface(
                        onClick = { player.play(mix.songs.shuffled(), 0) },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Shuffle", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GrooveArtistRow(artists: List<Artist>) {
    SectionHeader("Artists", subtitle = "From the Groove catalogue")
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(artists, key = { it.id }) { artist ->
            Column(
                modifier = Modifier.width(92.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GrooveArtwork(
                    fileId = artist.avatarFileId,
                    modifier = Modifier.size(80.dp),
                    shape = CircleShape,
                    contentDescription = artist.name,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    artist.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun HomeSkeleton() {
    Column(
        modifier = Modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.width(210.dp).height(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
                Box(Modifier.width(150.dp).height(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)))
            }
            GrooveLoading(Modifier.size(34.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(4) {
                Box(Modifier.width(72.dp).height(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface))
            }
        }
        Box(Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surface))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(2) {
                Box(Modifier.weight(1f).height(150.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MixDetailSheet(mix: HomeMix, onDismiss: () -> Unit) {
    val container = LocalGrooveContainer.current
    val player = container.player
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val toast = { message: String -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MixCover(mix.songs, Modifier.size(92.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "AUTOMATIC PLAYLIST",
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 1.3.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        mix.title,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${mix.subtitle} · ${mix.songs.size} tracks",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { player.play(mix.songs, 0) },
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play all")
                }
                Surface(
                    onClick = { player.play(mix.songs.shuffled(), 0) },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Shuffle", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
            ) {
                itemsIndexed(mix.songs, key = { _, song -> song.id }) { index, song ->
                    SongRow(
                        song = song,
                        index = index,
                        onClick = { player.playSong(song, mix.songs) },
                        onMessage = toast,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun trackControl(song: Song, queue: List<Song>): Pair<Boolean, () -> Unit> {
    val player = LocalGrooveContainer.current.player
    val playback = LocalHomePlayback.current
    val playing = playback.currentId == song.id && playback.playing
    return playing to {
        if (player.state.value.current?.id == song.id) player.togglePlayPause()
        else player.playSong(song, queue)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.grooveSection(
    title: String,
    songs: List<Song>,
) {
    if (songs.isEmpty()) return
    item(key = "header-$title") {
        SongGridSection(title, "Groove catalogue", songs)
    }
}

private fun interleave(first: List<Song>, second: List<Song>): List<Song> {
    val result = ArrayList<Song>(first.size + second.size)
    val count = maxOf(first.size, second.size)
    for (i in 0 until count) {
        first.getOrNull(i)?.let(result::add)
        second.getOrNull(i)?.let(result::add)
    }
    return result
}

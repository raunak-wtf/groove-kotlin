package com.groove.music.ui

import android.Manifest
import com.groove.music.ui.screens.OfflineMusic
import androidx.lifecycle.repeatOnLifecycle
import com.groove.music.data.ChatPush
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.automirrored.rounded.Chat
import com.groove.music.ui.screens.ChatDetailScreen
import com.groove.music.ui.screens.ChatScreen
import com.groove.music.ui.components.AddToPlaylistDialog
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.groove.music.GrooveApp
import com.groove.music.ui.components.MiniPlayer
import com.groove.music.ui.screens.BlendScreen
import com.groove.music.ui.screens.HomeScreen
import com.groove.music.ui.screens.JamScreen
import com.groove.music.ui.screens.LocalOpenMusicRoom
import com.groove.music.data.MusicRoom
import com.groove.music.ui.screens.LibraryScreen
import com.groove.music.ui.screens.LoginScreen
import com.groove.music.ui.screens.NowPlayingSheet
import com.groove.music.ui.screens.PlaylistScreen
import com.groove.music.ui.screens.SearchScreen
import com.groove.music.ui.screens.SettingsScreen
import com.groove.music.ui.theme.GrooveTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal val LocalUiOptions = androidx.compose.runtime.staticCompositionLocalOf { com.groove.music.data.UiOptions() }

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Rounded.Home),
    Tab("search", "Search", Icons.Rounded.Search),
    Tab("chat", "Chat", Icons.AutoMirrored.Rounded.Chat),
    Tab("library", "Library", Icons.Rounded.LibraryMusic),
    Tab("settings", "Settings", Icons.Rounded.Settings),
)

internal fun dockIndex(route: String?, order: List<String> = tabs.map { it.route }): Int {
    val parent = when (val root = route?.substringBefore('/')) {
        "playlist", "jam", "blend" -> "library"
        else -> root ?: "home"
    }
    return order.indexOf(parent).coerceAtLeast(0)
}

@Composable
private fun MusicDock(route: String?, offline: Boolean, navigate: (String) -> Unit) {
    val ui = LocalUiOptions.current
    val items = remember(ui.dock) { ui.dock.map { id -> tabs.first { it.route == id } } }
    val selected = dockIndex(route, ui.dock)
    val position = animateFloatAsState(selected.toFloat(), tween(ui.slideMs), label = "Dock indicator")
    val highlighted by remember(position) { derivedStateOf { position.value.roundToInt() } }
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 6.dp).padding(bottom = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            Modifier.widthIn(max = ui.dockWidth.dp).fillMaxWidth()
                .shadow(5.dp, CircleShape).clip(CircleShape)
                .background(colors.surface).padding(horizontal = 4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val slotWidth = constraints.maxWidth.toFloat() / tabs.size
            // The indicator moves independently so taps never resize or move their targets.
            Box(
                Modifier.fillMaxWidth(1f / tabs.size).height(ui.indicatorHeight.dp)
                    .offset { IntOffset((position.value * slotWidth).roundToInt(), 0) }
                    .padding(horizontal = 3.dp).background(colors.primary, CircleShape),
            )
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                items.forEachIndexed { index, tab ->
                    val active = index == selected
                    Box(
                        Modifier.weight(1f).height(ui.dockHeight.dp).clip(CircleShape)
                            .selectable(selected = active, role = Role.Tab) {
                                if (!active) navigate(tab.route)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            tab.icon,
                            if (offline && tab.route == "chat") "Chat, offline" else tab.label,
                            modifier = Modifier.size(ui.iconSize.dp),
                            tint = if (index == highlighted) colors.onPrimary else colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GrooveRoot() {
    val context = LocalContext.current
    val container = (context.applicationContext as GrooveApp).container
    val mode by container.connectivity.mode.collectAsState()
    val ui by container.update.ui.state.collectAsState()
    CompositionLocalProvider(LocalUiOptions provides ui.options, LocalGrooveContainer provides container, LocalOffline provides mode.offline) {
        val session by container.session.session.collectAsState()
        val theme by container.settings.theme.collectAsState()
        LaunchedEffect(session?.token, mode.offline) {
            if (session != null && !mode.offline) ChatPush.register(context.applicationContext as GrooveApp)
            if (session == null) {
                ChatPush.openThread.value = null
                ChatPush.clear(context)
            }
        }
        LaunchedEffect(session == null) {
            // An unauthenticated cold start has no player to stop. Avoid creating
            // a media service connection and progress ticker just to clear it.
            if (session == null) container.activePlayer()?.clear() ?: container.settings.clearPlayerState()
        }
        GrooveTheme(themeMode = theme) {
            val window = LocalActivity.current?.window
            val light = MaterialTheme.colorScheme.background.luminance() > .5f
            SideEffect {
                if (window != null) {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    bars.isAppearanceLightStatusBars = light
                    bars.isAppearanceLightNavigationBars = light
                }
            }
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Column(Modifier.fillMaxSize()) {
                    com.groove.music.ui.components.UpdateBanner()
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (session == null && mode.offline) {
                            Column(Modifier.systemBarsPadding()) {
                                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Text("Connect to the internet to sign in.")
                                }
                                if (mode.manual) androidx.compose.material3.TextButton(
                                    onClick = { container.connectivity.manual(false) },
                                    modifier = Modifier.padding(horizontal = 20.dp)
                                ) { Text("Use automatic connectivity") }
                            }
                        } else if (session == null) {
                            LoginScreen()
                        } else {
                            androidx.compose.runtime.key(session?.user?.id) { MainScaffold() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MainScaffold() {
    val hub = remember { GameHub() }
    CompositionLocalProvider(LocalGames provides hub) {
        GrooveScaffold()
        GameHost(hub)
    }
}

@Composable
private fun GrooveScaffold() {
    val container = LocalGrooveContainer.current
    val context = LocalContext.current
    val offline = LocalOffline.current
    val navController = rememberNavController()
    val openMusicRoom: (MusicRoom, String) -> Unit = remember(navController) {
        { room, id ->
            val routeName = if (room == MusicRoom.Jam) "jam" else "blend"
            navController.navigate("$routeName/$id") { launchSingleTop = true }
        }
    }
    val openThread by ChatPush.openThread.collectAsState()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val thread = backStack?.arguments?.getString("id")?.takeIf { route == "chat/{id}" }
    LaunchedEffect(openThread, offline) {
        val target = openThread ?: return@LaunchedEffect
        if (!offline) {
            if (thread != target) navController.navigate("chat/$target") { launchSingleTop = true }
            ChatPush.openThread.value = null
        }
    }
    val chatLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(chatLifecycle, thread) {
        if (thread != null) {
            chatLifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                ChatPush.visibleThread = thread
                ChatPush.clear(context, thread)
                try { kotlinx.coroutines.awaitCancellation() } finally { ChatPush.visibleThread = null }
            }
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val playbackError by remember(container) {
        container.player.state.map { it.error }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val downloadErrors by container.downloads.errors.collectAsState()
    var playerPage by rememberSaveable { mutableStateOf<String?>(null) }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(offline) {
        if (!offline && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(offline, route) {
        if (offline && (route == "chat" || route == "chat/{id}")) {
            navController.popBackStack("home", inclusive = false)
        }
    }
    LaunchedEffect(offline) {
        if (!offline) runCatching { container.api.me() }
    }
    LaunchedEffect(playbackError) {
        val error = playbackError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(error)
        container.player.clearError()
    }
    LaunchedEffect(downloadErrors) {
        val error = downloadErrors.values.firstOrNull() ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(error)
        container.downloads.dismissErrors()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            val actions = LocalUiOptions.current.quickCreate
            if (!offline && tabs.any { it.route == route } && actions.isNotEmpty()) {
                QuickCreate(actions) { destination -> navController.navigate(destination) }
            }
        },
        bottomBar = {
            Column {
                GrooveTheme("dark") {
                    MiniPlayer(onExpand = { playerPage = "player" }, onQueue = { playerPage = "queue" })
                }
                if (route != "chat/{id}") {
                    MusicDock(route, offline) { destination ->
                        if (offline && destination == "chat") {
                            android.widget.Toast.makeText(context, "Chat is available online", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            navController.navigate(destination) {
                                popUpTo("home") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.fillMaxSize().padding(padding).then(if (route == "chat/{id}") Modifier.imePadding() else Modifier),
        ) {
            composable("home") { if (LocalOffline.current) OfflineMusic("On this device") else HomeScreen() }
            composable("chat") { if (LocalOffline.current) OfflineMusic("On this device") else CompositionLocalProvider(LocalOpenMusicRoom provides openMusicRoom) {
                ChatScreen(onOpenConversation = { id -> navController.navigate("chat/$id") })
            } }
            composable("search") { if (LocalOffline.current) OfflineMusic("Search") else SearchScreen() }
            composable("library") {
                if (LocalOffline.current) OfflineMusic("Library") else LibraryScreen(
                    onOpenPlaylist = { id -> navController.navigate("playlist/$id") },
                    onOpenJam = { id -> navController.navigate("jam/$id") },
                    onOpenBlend = { id -> navController.navigate("blend/$id") },
                )
            }
            composable("chat/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                if (LocalOffline.current) OfflineMusic("On this device") else CompositionLocalProvider(LocalOpenMusicRoom provides openMusicRoom) {
                    ChatDetailScreen(conversationId = id, onBack = { navController.popBackStack() })
                }
            }
            composable("settings") { SettingsScreen() }
            composable("playlist/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                if (LocalOffline.current) OfflineMusic("Library") else PlaylistScreen(playlistId = id, onBack = { navController.popBackStack() })
            }
            composable("jam/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                if (LocalOffline.current) OfflineMusic("Jam") else JamScreen(jamId = id, onBack = { navController.popBackStack() })
            }
            composable("blend/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                if (LocalOffline.current) OfflineMusic("Blend") else BlendScreen(blendId = id, onBack = { navController.popBackStack() })
            }
        }
    }

    val playlistSong by container.player.playlistRequest.collectAsState()
    if (!offline) playlistSong?.let { song ->
        androidx.compose.runtime.key(song.id) {
            AddToPlaylistDialog(song = song, onDismiss = {
                container.player.playlistRequest.value = null
                context.getSystemService(android.app.NotificationManager::class.java).cancel(1002)
            }, onMessage = { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() })
        }
    }

    playerPage?.let { page ->
        GrooveTheme("dark") {
            NowPlayingSheet(initialPage = page, onDismiss = { playerPage = null }) { destination ->
                playerPage = null
                navController.navigate(destination)
            }
        }
    }
}

package com.groove.music.ui

import android.Manifest
import com.groove.music.ui.screens.OfflineMusic
import androidx.lifecycle.repeatOnLifecycle
import com.groove.music.data.ChatPush
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Rounded.Home),
    Tab("search", "Search", Icons.Rounded.Search),
    Tab("chat", "Chat", Icons.AutoMirrored.Rounded.Chat),
    Tab("library", "Library", Icons.Rounded.LibraryMusic),
    Tab("settings", "Settings", Icons.Rounded.Settings),
)

@Composable
fun GrooveRoot() {
    val context = LocalContext.current
    val container = (context.applicationContext as GrooveApp).container
    val mode by container.connectivity.mode.collectAsState()
    CompositionLocalProvider(LocalGrooveContainer provides container, LocalOffline provides mode.offline) {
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
            if (session == null) container.player.clear()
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
        bottomBar = {
            Column {
                GrooveTheme("dark") {
                    MiniPlayer(onExpand = { playerPage = "player" }, onQueue = { playerPage = "queue" })
                }
                if (route != "chat/{id}") Row(Modifier.navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                    .fillMaxWidth().shadow(8.dp, CircleShape).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface).padding(6.dp).selectableGroup()) {
                    tabs.filterNot { offline && it.route == "chat" }.forEach { tab ->
                        val selected = route == tab.route ||
                    (tab.route == "library" && route in listOf("playlist/{id}", "jam/{id}", "blend/{id}")) ||
                    (tab.route == "chat" && route == "chat/{id}")
                        val colors = MaterialTheme.colorScheme
                        val background by animateColorAsState(if (selected) colors.primary else Color.Transparent)
                        val weight by androidx.compose.animation.core.animateFloatAsState(if (selected) 1.9f else 1f)
                        Row(
                            Modifier.weight(weight).height(48.dp).clip(CircleShape).background(background).selectable(selected, role = Role.Tab) {
                                navController.navigate(tab.route) {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(tab.icon, if (selected) null else tab.label,
                                tint = if (selected) colors.onPrimary else colors.onSurfaceVariant)
                            AnimatedVisibility(visible = selected) {
                                Text(tab.label, modifier = Modifier.padding(start = 4.dp), maxLines = 1,
                                    style = MaterialTheme.typography.labelSmall, color = colors.onPrimary)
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
            NowPlayingSheet(initialPage = page, onDismiss = { playerPage = null })
        }
    }
}

package com.groove.music.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.svg.SvgDecoder
import com.groove.music.data.*
import kotlinx.coroutines.*

internal val LocalGames = staticCompositionLocalOf<GameHub> { error("No game host") }
@kotlinx.serialization.Serializable internal data class GameTarget(val id: String, val name: String, val group: Boolean = false)
@kotlinx.serialization.Serializable internal data class GameSession(val game: Game, val room: String?, val solo: Boolean, val target: GameTarget?)

internal class GameHub {
    var visible by mutableStateOf(false)
    var pending by mutableStateOf<GameLink?>(null)
    var target by mutableStateOf<GameTarget?>(null)
    fun show(link: GameLink? = null, chat: GameTarget? = null) {
        target = chat
        pending = link
        visible = true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameHost(hub: GameHub) {
    val context = LocalContext.current
    val app = LocalGrooveContainer.current
    val account by app.session.session.collectAsState()
    val user = account?.user ?: return
    val activity = androidx.activity.compose.LocalActivity.current as? com.groove.music.MainActivity
    val incoming = activity?.gameInvite?.collectAsState()?.value
    val offline = LocalOffline.current
    LaunchedEffect(incoming, offline) {
        if (incoming != null && !offline) {
            activity.gameInvite.value = null
            hub.show(incoming)
        }
    }
    val prefs = remember { context.getSharedPreferences("games_options", 0) }
    val key = "presence-${user.id}"
    val hasChrome = remember { chromeAvailable(context) }
    var chrome by remember { mutableStateOf(chromePreferred(context)) }
    var sharing by remember(key) { mutableStateOf(prefs.getBoolean(key, false)) }
    if (!hub.visible) return
    var games by remember { mutableStateOf(emptyList<Game>()) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var friends by remember { mutableStateOf(false) }
    var choice by remember { mutableStateOf<Game?>(null) }
    var target by remember { mutableStateOf(hub.target) }
    fun start(game: Game, room: String? = null, solo: Boolean = false) {
        hub.visible = false
        val session = GameSession(game, room, solo, if (solo) null else target)
        context.startActivity(GameActivity.intent(context, session, user.id))
    }
    LaunchedEffect(retry, offline) {
        if (offline) return@LaunchedEffect
        failed = false
        try {
            games = GameCatalog.load(context, retry > 0) { games = it }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        val link = hub.pending ?: return@LaunchedEffect
        if (games.isEmpty()) return@LaunchedEffect
        hub.pending = null
        val match = games.find { it.is_active && it.slug == link.slug }
        if (match != null) start(match, link.room)
        else Toast.makeText(context, "This game is unavailable", Toast.LENGTH_SHORT).show()
    }
    ModalBottomSheet(
        onDismissRequest = { hub.visible = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.88f).padding(horizontal = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SportsEsports, null, tint = MaterialTheme.colorScheme.primary)
                Text("Mini games", Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = { retry++ }) { Icon(Icons.Rounded.Refresh, "Refresh games") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!friends, { friends = false }, { Text("Games") })
                FilterChip(friends, { friends = true }, { Text("Friends") },
                    leadingIcon = { Icon(Icons.Rounded.People, null) })
            }
            if (hasChrome && !friends) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Use Chrome for games", Modifier.weight(1f))
                    Switch(chrome, { chrome = it; prefs.edit().putBoolean("chrome", it).apply() })
                }
            }
            when {
                offline -> Text("Connect to the internet to play.")
                friends -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Show my game to friends", Modifier.weight(1f))
                        Switch(sharing, { sharing = it; prefs.edit().putBoolean(key, it).apply() })
                    }
                    Text("Friends are people you’ve exchanged messages with. Room codes stay private.",
                        style = MaterialTheme.typography.bodySmall)
                    GameFriendList(games) { friend ->
                        target = GameTarget(friend.conversation, friend.name)
                        friends = false
                    }
                }
                else -> {
                    if (target != null) TextButton(onClick = { target = null }) {
                        Text("Invite ${target?.name} after creating a room  ×")
                    }
                    if (failed) TextButton(onClick = { retry++ }) {
                        Text(if (games.isEmpty()) "Couldn’t load games · Retry" else "Showing saved games · Retry")
                    }
                    if (!failed && games.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                    LazyVerticalGrid(GridCells.Adaptive(138.dp), contentPadding = PaddingValues(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(games, key = { it.slug }) { game ->
                            Card(onClick = { choice = game }, enabled = game.is_active, shape = RoundedCornerShape(22.dp)) {
                                AsyncImage(
                                    model = remember(game.avatar_url) {
                                        ImageRequest.Builder(context).data(game.avatar_url)
                                            .decoderFactory(SvgDecoder.Factory()).build()
                                    }, contentDescription = null, contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                )
                                Column(Modifier.padding(12.dp)) {
                                    Text(game.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val count = if (game.min_players == game.max_players) "${game.min_players}" else "${game.min_players}–${game.max_players}"
                                    Text("$count players", style = MaterialTheme.typography.bodySmall)
                                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(if (game.is_active) Icons.Rounded.PlayCircle else Icons.Rounded.Schedule,
                                            null, tint = MaterialTheme.colorScheme.primary)
                                        Text(if (game.is_active) " Play" else " Coming soon", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    choice?.let { game ->
        var code by remember(game.slug) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { choice = null }, title = { Text(game.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if ("multiplayer" in game.modes) {
                        Text(if (chrome) "Your display name is shared with the game. Tap ♫ in Chrome to invite friends or control music."
                            else "Your display name is shared with the game. Create a room in the lobby, then tap Invite.")
                        Button({ start(game) }, Modifier.fillMaxWidth()) { Text("Open multiplayer lobby") }
                        OutlinedTextField(code, { code = it.uppercase().filter { c -> c in 'A'..'Z' || c in '0'..'9' }.take(6) },
                            label = { Text("Room code") }, singleLine = true)
                        OutlinedButton({ start(game, code) }, Modifier.fillMaxWidth(), enabled = code.length == 6) { Text("Join room") }
                    }
                    if ("solo" in game.modes) OutlinedButton({ start(game, solo = true) }, Modifier.fillMaxWidth()) { Text("Play solo") }
                }
            }, confirmButton = { TextButton({ choice = null }) { Text("Cancel") } })
    }
}

@Composable
internal fun GameFriendList(games: List<Game>, select: (GameFriend) -> Unit) {
    val api = LocalGrooveContainer.current.api
    var peers by remember { mutableStateOf<List<GameFriend>?>(null) }
    var error by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { active = true; onPauseOrDispose { active = false } }
    LaunchedEffect(active, retry) {
        while (active && isActive) {
            try {
                peers = api.gameFriends().sortedByDescending { if (it.game != null) 2 else if (it.online) 1 else 0 }
                error = false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            delay(30000)
        }
    }
    if (error) TextButton({ retry++ }) { Text("Couldn’t refresh friends · Retry") }
    else if (peers == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    else if (peers.isNullOrEmpty()) Text("Exchange messages with a friend to invite them here.", Modifier.padding(vertical = 16.dp))
    LazyColumn {
        items(peers.orEmpty(), key = { it.conversation }) { friend ->
            val game = friend.game?.let { id -> games.find { it.slug == id }?.name ?: id.replace('-', ' ') }
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(if (friend.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(friend.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(game?.let { "Playing $it" } ?: if (friend.online) "Online" else "Offline",
                        style = MaterialTheme.typography.bodySmall)
                }
                TextButton({ select(friend) }) { Text("Invite") }
            }
        }
    }
}

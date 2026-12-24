package com.groove.music.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.view.View
import android.webkit.*
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.groove.music.ui.components.SongRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.groove.music.data.*
import java.util.UUID
import kotlinx.coroutines.*

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun GamePlayer(session: GameSession, user: User, sharing: Boolean, leave: () -> Unit) {
    val app = LocalGrooveContainer.current
    val activity = LocalActivity.current
    val game = session.game
    val url = remember(session) { game.launch(user.name, session.room, session.solo) }
    var room by remember { mutableStateOf(session.room) }
    var confirm by remember { mutableStateOf(false) }
    var invite by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var retry by remember { mutableIntStateOf(0) }
    var resumed by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    DisposableEffect(activity, game.orientation) {
        val old = activity?.requestedOrientation
        activity?.requestedOrientation = if (game.orientation == "landscape") ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { if (old != null) activity.requestedOrientation = old }
    }
    LifecycleResumeEffect(Unit) {
        resumed = true
        web?.onResume()
        onPauseOrDispose { resumed = false; web?.onPause() }
    }
    LaunchedEffect(resumed, sharing, failed) {
        if (!sharing || !resumed || failed) return@LaunchedEffect
        val id = UUID.randomUUID().toString()
        try {
            while (isActive && app.session.session.value?.user?.id == user.id) {
                optionalFeed { app.api.gamePresence(game.slug, id) }
                delay(30000)
            }
        } finally {
            if (app.session.session.value?.user?.id == user.id) withContext(NonCancellable + Dispatchers.IO) {
                optionalFeed { app.api.gamePresence(null, id) }
            }
        }
    }
    Dialog(onDismissRequest = { confirm = true }, properties = DialogProperties(
        usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false,
    )) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ confirm = true }) { Icon(Icons.Rounded.Close, "Leave game") }
                    Text(game.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!session.solo) TextButton({
                        // A single-page lobby can update history without a new page load.
                        web?.url?.let { GameLink.parse(it) }?.takeIf { it.slug == game.slug }?.let { room = it.room }
                        invite = true
                    }) {
                        Icon(Icons.Rounded.PersonAdd, null)
                        Text(" Invite")
                    }
                    MusicPicker()
                }
                if (loading && !failed) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Button({ failed = false; loading = true; retry++ }) { Text("Couldn’t load game · Retry") }
                    }
                } else key(retry) {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        factory = { context ->
                            WebView(context).apply {
                                web = this
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    setSupportZoom(false)
                                    builtInZoomControls = false
                                    displayZoomControls = false
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    javaScriptCanOpenWindowsAutomatically = false
                                }
                                overScrollMode = View.OVER_SCROLL_NEVER
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                        val next = request.url.toString()
                                        if (!gameOrigin(next)) return true
                                        if (request.isForMainFrame && request.url.path == "/") {
                                            confirm = true
                                            return true
                                        }
                                        return false
                                    }
                                    override fun doUpdateVisitedHistory(view: WebView, value: String, reload: Boolean) {
                                        val link = GameLink.parse(value, false)
                                        room = link?.takeIf { it.slug == game.slug }?.room
                                        if (gameOrigin(value) && android.net.Uri.parse(value).path == "/") leave()
                                    }
                                    override fun onPageFinished(view: WebView, value: String) { loading = false }
                                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                        if (request.isForMainFrame) failed = true
                                    }
                                    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                                        if (request.isForMainFrame) failed = true
                                    }
                                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                        failed = true
                                        return true
                                    }
                                }
                                loadUrl(url)
                            }
                        },
                        onRelease = { view -> web = null; view.destroy() },
                    )
                }
                PlayerControls()
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Leave ${game.name}?") },
        text = { Text("Are you sure you want to leave the game?") },
        confirmButton = { TextButton(leave) { Text("Leave") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Keep playing") } })
    if (invite) GameInviteSheet(session, user, room) { invite = false }
}

@Composable
private fun PlayerControls() {
    val player = LocalGrooveContainer.current.player
    val playing by player.state.collectAsState()
    val song = playing.current ?: return
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.primaryArtist.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton({ player.previous() }) { Icon(Icons.Rounded.SkipPrevious, "Previous song") }
        IconButton({ player.togglePlayPause() }) {
            Icon(if (playing.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (playing.isPlaying) "Pause music" else "Play music")
        }
        IconButton({ player.next() }) { Icon(Icons.Rounded.SkipNext, "Next song") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GameInviteSheet(session: GameSession, user: User, room: String?, dismiss: () -> Unit) {
    val app = LocalGrooveContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember(room) { mutableStateOf(room.orEmpty()) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = { if (!sending) dismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().imePadding()) {
            Text("Invite to ${session.game.name}", style = MaterialTheme.typography.titleLarge)
            if (room == null) {
                Text("Create a room in the lobby first, then enter its six-character code.")
                OutlinedTextField(code, { code = it.uppercase().filter { c -> c in 'A'..'Z' || c in '0'..'9' }.take(6) },
                    singleLine = true, label = { Text("Room code") })
            } else Text("Room $room", style = MaterialTheme.typography.titleMedium)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (code.length == 6) {
                val link = GameLink(session.game.slug, code).share()
                fun send(target: GameTarget) {
                    val id = target.id
                    if (sending) return
                    sending = true
                    scope.launch {
                        try {
                            check(app.session.session.value?.user?.id == user.id)
                            if (target.group) {
                                app.api.groupAction(GroupChange("send", id, link))
                            } else {
                                val wire = withContext(Dispatchers.IO) {
                                    val key = app.session.privateCode("${user.id}/$id")?.let(::PrivateChat)
                                    val sample = app.api.chatMessages(id).messages.lastOrNull { it.content.startsWith(PRIVATE_PREFIX) }
                                    if (sample != null) requireNotNull(key) { "Unlock the private chat first" }.open(sample)
                                    key?.seal(id, user.id, null, link, null) ?: link
                                }
                                check(app.session.session.value?.user?.id == user.id)
                                app.api.sendChatMessage(id, wire)
                            }
                            android.widget.Toast.makeText(context, "Invite sent", android.widget.Toast.LENGTH_SHORT).show()
                            dismiss()
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = e.message ?: "Couldn’t send invite" }
                        finally { sending = false }
                    }
                }
                if (sending) LinearProgressIndicator(Modifier.fillMaxWidth())
                session.target?.let { target ->
                    Button({ send(target) }, enabled = !sending) { Text("Send to ${target.name}") }
                }
                TextButton({
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, link)
                    }, "Share room"))
                }) { Icon(Icons.Rounded.Share, null); Text(" Share link") }
                GameFriendList(listOf(session.game)) { send(GameTarget(it.conversation, it.name)) }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicPicker() {
    var visible by remember { mutableStateOf(false) }
    IconButton({ visible = true }) { Icon(Icons.Rounded.MusicNote, "Choose music") }
    if (!visible) return
    val app = LocalGrooveContainer.current
    var songs by remember {
        mutableStateOf((app.player.state.value.queue + app.downloads.downloads.value.values.map { it.song }).distinctBy { it.id })
    }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        val popular = optionalFeed { withContext(Dispatchers.IO) { app.api.songs(limit = 24) } }.orEmpty()
        songs = (songs + popular).distinctBy { it.id }
        loading = false
    }
    ModalBottomSheet(onDismissRequest = { visible = false }) {
        Text("Play music", Modifier.padding(horizontal = 18.dp), style = MaterialTheme.typography.titleLarge)
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!loading && songs.isEmpty()) Text("No music available right now", Modifier.padding(18.dp))
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
            items(songs, key = { it.id }) { song ->
                SongRow(song, { app.player.playSong(song, songs); visible = false })
            }
        }
    }
}

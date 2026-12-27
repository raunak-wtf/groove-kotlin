package com.groove.music.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.pm.ActivityInfo
import android.view.View
import android.webkit.*
import androidx.core.view.doOnLayout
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
import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.groove.music.data.*
import java.util.UUID
import kotlinx.coroutines.*

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun GamePlayer(session: GameSession, user: User, sharing: Boolean, leave: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val game = session.game
    val canBundle = BundledGames.supported(game.slug) && game.start_url.contains("/games/play?")
    var bundled by remember(session) { mutableStateOf(canBundle) }
    var framed by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var launchRoom by remember { mutableStateOf(session.room) }
    val url = remember(session, launchRoom) { game.launch(user.name, launchRoom, session.solo) }
    var room by remember { mutableStateOf(session.room) }
    var confirm by remember { mutableStateOf(false) }
    var invite by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val failed = problem != null
    val loadError = "Couldn’t load the game. Check your connection and try again."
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
    fun restart(inFrame: Boolean) {
        launchRoom = room ?: launchRoom
        framed = inFrame
        problem = null
        loading = true
        retry++
    }
    fun openBrowser() {
        // Explicit browser selection avoids dispatching verified game links back into Groove.
        val generic = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val browsers = context.packageManager.queryIntentActivities(generic, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }.distinct().filterNot { it == context.packageName }
        val launch = game.launch(user.name, room ?: launchRoom, session.solo)
        val targets = browsers.map { Intent(Intent.ACTION_VIEW, Uri.parse(launch)).setPackage(it) }
        try {
            if (targets.isEmpty()) throw android.content.ActivityNotFoundException()
            context.startActivity(if (targets.size == 1) targets.first() else
                Intent.createChooser(targets.first(), "Open game").putExtra(Intent.EXTRA_INITIAL_INTENTS, targets.drop(1).toTypedArray()))
            leave()
        } catch (_: android.content.ActivityNotFoundException) {
            problem = "Install or update a browser to open this game."
        }
    }
    // Read the current SPA route only when needed. The room may have been created
    // after the initial page load, including inside the same-origin iframe.
    fun withRoom(action: () -> Unit) {
        val view = web
        if (view == null || !framed) {
            view?.url?.let { GameLink.parse(it) }?.takeIf { it.slug == game.slug }?.let { room = it.room }
            action()
            return
        }
        view.evaluateJavascript("document.getElementById('game')?.contentWindow.location.href") { result ->
            if (web === view) {
                val value = runCatching { org.json.JSONTokener(result).nextValue() as String }.getOrNull()
                value?.let { GameLink.parse(it, false) }?.takeIf { it.slug == game.slug }?.let { room = it.room }
                action()
            }
        }
    }
    GamePresence(game.slug, user.id, sharing && resumed && !failed && !loading)
    BackHandler { confirm = true }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ confirm = true }) { Icon(Icons.Rounded.Close, "Leave game") }
                Text(game.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!session.solo) TextButton({
                    withRoom { invite = true }
                }) {
                    Icon(Icons.Rounded.PersonAdd, null)
                    Text(" Invite")
                }
                MusicPicker()
                Box {
                    IconButton({ options = true }) { Icon(Icons.Rounded.MoreVert, "Game options") }
                    DropdownMenu(expanded = options, onDismissRequest = { options = false }) {
                        DropdownMenuItem(text = { Text("Reload game") }, onClick = {
                            options = false
                            withRoom { restart(framed) }
                        })
                        DropdownMenuItem(text = { Text(if (framed) "Reload in direct view" else "Reload in frame") }, onClick = {
                            options = false
                            withRoom { restart(!framed) }
                        })
                        if (canBundle) DropdownMenuItem(
                            text = { Text(if (bundled) "Reload from website" else "Reload built-in version") },
                            onClick = {
                                options = false
                                withRoom { bundled = !bundled; restart(framed) }
                            },
                        )
                        DropdownMenuItem(text = { Text("Open in browser") }, onClick = {
                            options = false
                            withRoom { openBrowser() }
                        })
                    }
                }
            }
            if (loading && !failed) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (failed) {
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(problem.orEmpty())
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button({ restart(framed) }) { Text("Retry") }
                        OutlinedButton({ openBrowser() }) { Text("Open in browser") }
                    }
                }
            } else key(retry) {
                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { context ->
                        val useBundle = bundled
                        val assets = context.assets
                        WebView(context).apply {
                            web = this
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                            settings.apply {
                                if (retry > 0) cacheMode = WebSettings.LOAD_NO_CACHE
                                javaScriptEnabled = true
                                mediaPlaybackRequiresUserGesture = false
                                useWideViewPort = true
                                domStorageEnabled = true
                                setSupportZoom(false)
                                builtInZoomControls = false
                                displayZoomControls = false
                                allowFileAccess = false
                                allowContentAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                javaScriptCanOpenWindowsAutomatically = false
                                setSupportMultipleWindows(false)
                                setGeolocationEnabled(false)
                                safeBrowsingEnabled = true
                                allowFileAccessFromFileURLs = false
                                allowUniversalAccessFromFileURLs = false
                            }
                            overScrollMode = View.OVER_SCROLL_NEVER
                            keepScreenOn = true
                            isFocusableInTouchMode = true
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                                    if (!gameRequestAllowed(request.url.toString(), request.isForMainFrame)) {
                                        return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), null)
                                    }
                                    return if (useBundle) BundledGames.intercept(assets, request, game.slug) else null
                                }
                                override fun onPageStarted(view: WebView, value: String, favicon: android.graphics.Bitmap?) {
                                    if (!gameOrigin(value)) {
                                        view.stopLoading()
                                        if (web === view) problem = loadError
                                    }
                                }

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
                                    if (web !== view || framed) return
                                    val link = GameLink.parse(value, false)
                                    room = link?.takeIf { it.slug == game.slug }?.room
                                    if (gameOrigin(value) && android.net.Uri.parse(value).path == "/") leave()
                                }
                                override fun onPageFinished(view: WebView, value: String) {
                                    if (web !== view) return
                                    loading = false
                                    if (gameOrigin(value)) view.evaluateJavascript(GAME_VIEWPORT, null)
                                }
                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (web === view && request.isForMainFrame) problem = loadError
                                }
                                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                                    if (web === view && request.isForMainFrame) problem = loadError
                                }
                                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                    if (web === view) problem = "The game renderer stopped. Retry or open it in your browser."
                                    return true
                                }
                            }
                            // Let Android measure the player after the orientation change first.
                            doOnLayout {
                                if (web === this) {
                                    if (framed) loadDataWithBaseURL(Uri.parse(url).buildUpon().path("/groove-embed/").clearQuery().fragment(null).build().toString(), gameFrame(url), "text/html", "UTF-8", url)
                                    else loadUrl(url)
                                }
                            }
                        }
                    },
                    onRelease = { view -> if (web === view) web = null; view.destroy() },
                )
            }
            PlayerControls()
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
internal fun PlayerControls() {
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
internal fun GameInviteSheet(session: GameSession, user: User, room: String?, dismiss: () -> Unit) {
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
internal fun MusicPicker() {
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


@Composable
internal fun GamePresence(slug: String, owner: String, enabled: Boolean) {
    val app = LocalGrooveContainer.current
    LaunchedEffect(enabled, owner, slug) {
        if (!enabled) return@LaunchedEffect
        val id = UUID.randomUUID().toString()
        try {
            while (isActive && app.session.session.value?.user?.id == owner) {
                optionalFeed { app.api.gamePresence(slug, id) }
                delay(30000)
            }
        } finally {
            if (app.session.session.value?.user?.id == owner) withContext(NonCancellable + Dispatchers.IO) {
                optionalFeed { app.api.gamePresence(null, id) }
            }
        }
    }
}

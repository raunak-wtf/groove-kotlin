package com.groove.music.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.*
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.CachePolicy
import com.groove.music.data.*
import com.groove.music.ui.LocalGrooveContainer
import java.io.File
import kotlinx.coroutines.*
import okhttp3.Request

@Composable
internal fun ChatViewer(files: List<ChatAttachment>, first: ChatAttachment, close: () -> Unit) {
    val gallery = remember(first) { files.ifEmpty { listOf(first) } }
    var index by remember(first) { mutableIntStateOf(gallery.indexOf(first).coerceAtLeast(0)) }
    val file = gallery[index]
    val api = LocalGrooveContainer.current.api
    val owner = LocalGrooveContainer.current.session.session.value?.user?.id ?: return
    val context = LocalContext.current

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false,
        securePolicy = if (file.privateKey != null) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)) {
        key(index) {
            val scope = rememberCoroutineScope()
            val url = api.chatFileUrl(file.fileId)
            var local by remember { mutableStateOf<File?>(null) }
            var error by remember { mutableStateOf<String?>(null) }
            var retry by remember { mutableIntStateOf(0) }
            var saving by remember { mutableStateOf(false) }
            LaunchedEffect(retry) {
                if (file.privateKey == null) return@LaunchedEffect
                var temp: File? = null
                try {
                    withContext(Dispatchers.IO) {
                        val target = File.createTempFile("chat-view-", ".tmp", context.cacheDir)
                        temp = target
                        ChatMediaCache(context.cacheDir, api.client).open(owner, url, file, target)
                    }
                    local = temp
                    awaitCancellation()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = "Couldn’t download or verify this attachment" }
                finally { local = null; temp?.delete() }
            }
            val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(file.mime)) { uri ->
                if (uri != null) scope.launch {
                    saving = true
                    try {
                        withContext(Dispatchers.IO) {
                            checkNotNull(context.contentResolver.openOutputStream(uri)).use { output ->
                                if (file.privateKey != null) checkNotNull(local).inputStream().use { it.copyTo(output) }
                                else api.client.newCall(Request.Builder().url(url).build()).execute().use {
                                    check(it.isSuccessful)
                                    it.body.byteStream().use { stream -> stream.copyTo(output, 65536) }
                                }
                            }
                        }
                        android.widget.Toast.makeText(context, "File saved", android.widget.Toast.LENGTH_SHORT).show()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { android.widget.Toast.makeText(context, "Save failed", android.widget.Toast.LENGTH_SHORT).show() }
                    finally { saving = false }
                }
            }
            val ready = file.privateKey == null || local != null
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = close) { Icon(Icons.Rounded.Close, "Close") }
                        Text(file.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (saving) CircularProgressIndicator(Modifier.size(24.dp))
                        else IconButton(enabled = ready, onClick = { save.launch(file.name.substringAfterLast('/')) }) {
                            Icon(Icons.Rounded.Download, "Save a copy")
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        when {
                            error != null -> Button(onClick = { error = null; retry++ }) { Text("Retry · $error") }
                            !ready -> CircularProgressIndicator()
                            file.mime.startsWith("image/") -> {
                                var scale by remember { mutableFloatStateOf(1f) }
                                var pan by remember { mutableStateOf(Offset.Zero) }
                                val model = remember(local, retry) {
                                    ImageRequest.Builder(context).data(local ?: url)
                                        .apply {
                                            if (local != null) {
                                                diskCachePolicy(CachePolicy.DISABLED)
                                                memoryCachePolicy(CachePolicy.DISABLED)
                                            }
                                        }.build()
                                }
                                val modifier = Modifier.fillMaxSize()
                                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = {
                                        scale = if (scale == 1f) 2.5f else 1f
                                        pan = Offset.Zero
                                    }) }
                                    .pointerInput(Unit) { detectTransformGestures { _, delta, zoom, _ ->
                                        scale = (scale * zoom).coerceIn(1f, 5f)
                                        val limit = (scale - 1f) / 2
                                        pan = Offset((pan.x + delta.x).coerceIn(-size.width * limit, size.width * limit),
                                            (pan.y + delta.y).coerceIn(-size.height * limit, size.height * limit))
                                    } }.graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y }
                                if (local != null) AsyncImage(model, file.name, modifier, contentScale = ContentScale.Fit,
                                    onError = { error = "Image unavailable" })
                                else ChatAsyncImage(url, file.name, modifier, ContentScale.Fit) { error = "Image unavailable" }
                            }
                            file.mime.startsWith("video/") || file.mime.startsWith("audio/") ->
                                ChatPlayback(local?.let { Uri.fromFile(it) } ?: Uri.parse(url), file.mime) { error = "Playback failed" }
                            else -> Text("${file.mime} · ${file.size / 1024} KB\nSave a copy to open this file.")
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(enabled = !saving && index > 0, onClick = { index-- }) { Icon(Icons.Rounded.ChevronLeft, "Previous") }
                        Text("${index + 1} of ${gallery.size}" + if (file.privateKey != null) "  ·  Private" else "")
                        IconButton(enabled = !saving && index < gallery.lastIndex, onClick = { index++ }) { Icon(Icons.Rounded.ChevronRight, "Next") }
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun ChatPlayback(uri: Uri, mime: String, failed: () -> Unit) {
    val context = LocalContext.current
    val container = LocalGrooveContainer.current
    val audio = mime.startsWith("audio/")
    val player = remember(uri) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(
                DefaultDataSource.Factory(context, OkHttpDataSource.Factory(container.api.client))
            ))
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) = failed()
                })
                setMediaItem(MediaItem.Builder().setUri(uri).setMimeType(mime).build())
                prepare()
                playWhenReady = true
            }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleResumeEffect(player) { onPauseOrDispose { player.pause() } }
    AndroidView(factory = { PlayerView(it).apply {
        this.player = player
        if (audio) controllerShowTimeoutMs = 0
    } }, modifier = if (audio) Modifier.fillMaxWidth().height(150.dp) else Modifier.fillMaxSize())
}

package com.groove.music.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.groove.music.AppContainer
import com.groove.music.data.JamState
import com.groove.music.data.SavedPlayerState
import com.groove.music.data.Song
import com.groove.music.data.localQueue
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerUiState(
    val connected: Boolean = false,
    val current: Song? = null,
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val error: String? = null,
)

class PlayerController(
    context: Context,
    private val container: AppContainer,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val json = container.json
    private val settings = container.settings
    private val api = container.api
    private val listening = container.listening

    private var controller: MediaController? = null
    private var connecting = false
    private val connectionListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (this@PlayerController.controller !== controller) return
            this@PlayerController.controller = null
            _state.update { it.copy(connected = false, isPlaying = false, isBuffering = false) }
        }
    }
    private val _state = MutableStateFlow(PlayerUiState(speed = settings.playbackSpeed.value))
    val state: StateFlow<PlayerUiState> = _state

    /** Non-null while this player is bound to a jam room. */
    val jam = MutableStateFlow<JamSession?>(null)
    private val inJam get() = jam.value != null

    internal val playlistRequest = MutableStateFlow<Song?>(null)
    private var songs: List<Song> = emptyList()
    private var lastCountedId: String? = null
    private var previousMediaId: String? = null
    private var manualRadioLoading = false
    private val autoplayRequests = AutoplayRequests()
    private var clearedQueue: List<Song>? = null
    private val _timer = MutableStateFlow<SleepTimer>(SleepTimer.Off)
    internal val timer: StateFlow<SleepTimer> = _timer

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    internal fun setSleepTimer(value: SleepTimer) {
        if (value != SleepTimer.Off && inJam) return
        _timer.value = value
        PlaybackService.activePlayer?.pauseAtEndOfMediaItems = value == SleepTimer.TrackEnd
    }

    internal fun endOfTrackPause() {
        if (timer.value == SleepTimer.TrackEnd) setSleepTimer(SleepTimer.Off)
    }

    internal fun skipSeconds(seconds: Int): Boolean {
        val c = controller ?: return false
        val limit = c.duration.takeIf { it > 0 } ?: state.value.durationMs
        if (limit <= 0 || !c.isCurrentMediaItemSeekable || inJam) return false
        seekTo(seekTarget(c.currentPosition, limit, seconds))
        return true
    }

    internal fun clearUpcoming(): List<Song> {
        val c = controller ?: return emptyList()
        val first = c.currentMediaItemIndex + 1
        if (inJam || c.shuffleModeEnabled || first !in 1 until songs.size) return emptyList()
        val removed = songs.drop(first)
        val size = songs.size
        songs = songs.take(first)
        clearedQueue = songs
        c.removeMediaItems(first, size)
        syncState()
        persist()
        return removed
    }

    internal fun canUndoClear() = songs === clearedQueue

    internal fun undoClear(removed: List<Song>): Boolean {
        val c = controller ?: return false
        if (removed.isEmpty() || songs !== clearedQueue || inJam ||
            (offline && removed.any { !container.downloads.isDownloaded(it.id) })) return false
        clearedQueue = null
        songs = songs + removed
        c.addMediaItems(removed.map(::mediaItem))
        syncState()
        persist()
        return true
    }

    internal suspend fun queueRadio(): Int {
        val c = controller ?: return 0
        val seed = state.value.current ?: return 0
        if (inJam || manualRadioLoading || autoplayRequests.loading) return 0
        val original = songs
        val index = c.currentMediaItemIndex
        val local = offline
        manualRadioLoading = true
        try {
            val candidates = when {
                local -> container.downloads.downloads.value.values.map { it.song }
                seed.youtubeId != null -> kotlinx.coroutines.withContext(Dispatchers.IO) {
                    com.groove.music.data.MusicCatalog.radio(requireNotNull(seed.youtubeId), seed.primaryArtist.name).map { it.asSong() }
                }
                else -> api.recommendations(20, songs.filter { it.youtubeId == null }.takeLast(100).map { it.id }, seed.id)
            }
            if (local != offline || inJam || songs !== original || index != c.currentMediaItemIndex ||
                c.currentMediaItem?.mediaId != seed.id) return 0
            val picks = radioPicks(seed, songs, candidates, local)
            if (picks.isEmpty()) return 0
            val at = index + 1
            listening.generated.addAll(picks.map { it.id })
            songs = songs.toMutableList().apply { addAll(at, picks) }
            c.addMediaItems(at, picks.map(::mediaItem))
            syncState()
            persist()
            return picks.size
        } finally {
            manualRadioLoading = false
        }
    }

    private var lastPersistAt = 0L

    private var autoAdvance = false
    private var consecutiveSkips = 0
    private var pending: PendingPlay? = null
    private data class PendingPlay(val songs: List<Song>, val index: Int, val positionMs: Long, val play: Boolean)

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            autoplayRequests.changeTrack()
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                listening.finish(false)
                lastCountedId = null
            } else if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) listening.finish(true)
            autoAdvance = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
            val oldId = previousMediaId
            val newId = mediaItem?.mediaId
            if (!offline && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && oldId != null && !oldId.startsWith("yt:") && oldId != newId) {
                scope.launch { api.signal(oldId, "finish") }
            }
            if (oldId != newId) lastCountedId = null
            previousMediaId = newId
            syncState()
            persist()
            // In a jam the host is the source of truth — publish every track change.
            if (newId != null && oldId != newId) postJamControl(songId = newId, isPlaying = true)
            if (newId != null) maybeCountPlay()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                autoAdvance = false
                consecutiveSkips = 0
                maybeCountPlay()
            }
            persist()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _state.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    isPlaying = controller?.isPlaying == true,
                )
            }
            if (playbackState == Player.STATE_ENDED) listening.finish(false)
            if (playbackState == Player.STATE_ENDED && controller?.playWhenReady == true && settings.autoplay.value && !inJam && songs !== clearedQueue && timer.value != SleepTimer.TrackEnd) {
                scope.launch { extendRadio(resume = true) }
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _state.update { it.copy(shuffle = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _state.update { it.copy(repeatMode = repeatMode) }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _state.update { it.copy(speed = playbackParameters.speed) }
        }

        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        override fun onPlayerError(error: PlaybackException) {
            val current = state.value.current
            if (current?.youtubeId != null && controller?.playWhenReady == true &&
                (!container.downloads.isDownloaded(current.id) || container.downloads.wasStreamed(current.id))) {
                val c = controller
                // MediaSession can drop custom exception classes during IPC.
                val local = PlaybackService.activePlayer?.takeIf { it.currentMediaItem?.mediaId == current.id }
                    ?.playerError
                val unavailable = (local ?: error).isUnavailableRecording()
                if (unavailable && (autoAdvance || consecutiveSkips > 0) && consecutiveSkips < 3 &&
                    c != null && c.hasNextMediaItem() && c.nextMediaItemIndex != c.currentMediaItemIndex) {
                    consecutiveSkips++
                    _state.update { it.copy(error = "Skipped unavailable track · ${current.title}") }
                    c.seekToNextMediaItem()
                    c.prepare()
                    c.play()
                    return
                }
                c?.pause()
                autoAdvance = false
                consecutiveSkips = 0
                _state.update { it.copy(isPlaying = false, isBuffering = false,
                    error = if (unavailable) "Audio unavailable for ${current.title}. Retry or skip this track."
                    else "Playback interrupted. Tap play to retry ${current.title}.") }
                return
            }
            val reason = generateSequence<Throwable>(error) { it.cause }
                .filterIsInstance<com.groove.music.data.YouTubeUnavailable>().firstOrNull()?.message
            _state.update { it.copy(error = reason ?: error.message ?: "Playback error", isBuffering = false) }
        }
    }

    private val offline get() = container.connectivity.offline
    private var switching = false

    private fun localPlayback() {
        syncJob?.cancel()
        playlistRequest.value = null
        val c = controller ?: return
        val index = c.currentMediaItemIndex
        val current = songs.getOrNull(index) ?: return
        val position = c.currentPosition.coerceAtLeast(0)
        val local = localQueue(songs, index, container.downloads.downloads.value)
        switching = true
        try {
            if (local == null) {
                val saved = SavedPlayerState(songs, current.id, position)
                saveJob?.cancel()
                savedSnapshot = null
                settings.savePlayerState(json.encodeToString(SavedPlayerState.serializer(), saved))
                c.pause()
                c.clearMediaItems()
                songs = emptyList()
                _state.value = PlayerUiState(connected = true, speed = c.playbackParameters.speed,
                    error = "Playback paused · This song isn’t downloaded")
                return
            }
            songs = local.songs
            if (container.downloads.wasStreamed(current.id)) {
                val resume = c.playWhenReady
                c.stop()
                c.setMediaItems(songs.map(::mediaItem), local.index, position)
                c.prepare()
                c.playWhenReady = resume
            } else {
                // Removing other items leaves the active decoder and position intact.
                for (i in local.removed.asReversed()) c.removeMediaItem(i)
            }
            syncState()
        } finally {
            switching = false
        }
    }

    init {
        scope.launch {
            container.connectivity.mode.map { it.offline }.distinctUntilChanged().collect { local ->
                if (local) {
                    localPlayback()
                    container.okHttpClient.dispatcher.cancelAll()
                } else if (songs.isEmpty()) restore()
            }
        }
        connect()
        scope.launch {
            while (isActive) {
                syncProgress()
                delay(if (controller?.isPlaying == true) 300 else 1000)
            }
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun connect() {
        if (controller?.isConnected == true || connecting) return
        connecting = true
        controller = null
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).setListener(connectionListener).buildAsync()
        future.addListener(
            {
                connecting = false
                runCatching { future.get().also { check(it.isConnected) } }.onSuccess { mediaController ->
                    controller = mediaController
                    mediaController.addListener(listener)
                    mediaController.setPlaybackSpeed(settings.playbackSpeed.value)
                    PlaybackService.activePlayer?.skipSilenceEnabled = settings.skipSilence.value
                    _state.update { it.copy(connected = true) }
                    val waiting = pending
                    pending = null
                    if (waiting != null) {
                        start(waiting.songs, waiting.index, waiting.positionMs, waiting.play)
                    } else {
                        restore()
                    }
                }.onFailure { error ->
                    pending = null
                    _state.update { it.copy(connected = false, error = error.message ?: "Player unavailable") }
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    private fun restore() {
        val c = controller ?: return
        if (container.session.token() == null || c.mediaItemCount > 0) return
        val saved = settings.loadPlayerState()?.let { raw ->
            runCatching { json.decodeFromString(SavedPlayerState.serializer(), raw) }.getOrNull()
        } ?: return
        if (saved.queue.isEmpty()) return
        val original = saved.queue.indexOfFirst { it.id == saved.currentId }.coerceAtLeast(0)
        val local = if (offline) localQueue(saved.queue, original, container.downloads.downloads.value) ?: return else null
        songs = local?.songs ?: saved.queue
        val index = local?.index ?: original
        val items = songs.map(::mediaItem)
        val restored = settings.restoredPosition(saved.positionMs).coerceAtLeast(0L)
        c.setMediaItems(items, index, restored)
        // Restore a paused queue without opening a network stream during startup.
        if (local != null || container.downloads.isDownloaded(songs[index].id)) c.prepare()
        previousMediaId = songs.getOrNull(index)?.id
        _state.update {
            it.copy(
                current = songs.getOrNull(index),
                queue = songs,
                currentIndex = index,
                positionMs = restored,
                durationMs = songs.getOrNull(index)?.durationMs ?: 0L,
                isPlaying = false,
                isBuffering = false,
                shuffle = c.shuffleModeEnabled,
                repeatMode = c.repeatMode,
            )
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun mediaItem(song: Song): MediaItem {
        com.groove.music.data.NativeMusic.shared.register(song)
        val uri = song.youtubeId?.let { Uri.parse("groove-yt://audio/$it") }
            ?: Uri.parse(api.audioUrl(song.audioFileId))
        val artwork = if (offline) null else api.mediaUrl(song.coverFileId)?.let(Uri::parse)
        return MediaItem.Builder()
            .setMediaId(song.id)
            .setCustomCacheKey(song.id)
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setIsPlayable(true)
                    .setTitle(song.title)
                    .setDurationMs(song.durationMs.takeIf { it > 0 })
                    .setArtist(song.primaryArtist.name)
                    .setAlbumTitle(song.genre.takeIf { it.isNotBlank() })
                    .setArtworkUri(artwork)
                    .build(),
            )
            .build()
    }

    private fun start(list: List<Song>, index: Int, positionMs: Long = 0L, play: Boolean = true) {
        if (offline) {
            val local = localQueue(list, index, container.downloads.downloads.value) ?: return
            if (local.removed.isNotEmpty()) return start(local.songs, local.index, positionMs, play)
        }
        val c = controller
        if (c == null || !c.isConnected) {
            pending = PendingPlay(list, index, positionMs, play)
            connect()
            return
        }
        consecutiveSkips = 0
        autoAdvance = false
        clearedQueue = null
        songs = list
        val safeIndex = index.coerceIn(0, list.lastIndex.coerceAtLeast(0))
        c.setMediaItems(list.map(::mediaItem), safeIndex, positionMs.coerceAtLeast(0))
        c.prepare()
        c.playWhenReady = play
        previousMediaId = list.getOrNull(safeIndex)?.id
        lastCountedId = null
        _state.update {
            it.copy(
                current = list.getOrNull(safeIndex),
                queue = list,
                currentIndex = safeIndex,
                positionMs = positionMs.coerceAtLeast(0),
                durationMs = list.getOrNull(safeIndex)?.durationMs ?: 0L,
                error = null,
            )
        }
        list.getOrNull(safeIndex)?.id?.let { postJamControl(songId = it, isPlaying = play) }
        persist()
    }

    fun play(songs: List<Song>, startIndex: Int = 0) {
        if (songs.isEmpty()) return
        listening.choose(songs.getOrNull(startIndex)?.id)
        start(songs, startIndex)
    }

    fun playSong(song: Song, contextQueue: List<Song> = listOf(song)) {
        val list = if (contextQueue.any { it.id == song.id }) contextQueue else listOf(song)
        val index = list.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        listening.choose(song.id)
        start(list, index)
    }

    fun playNext(song: Song) {
        listening.generated.remove(song.id)
        val c = controller
        if (c == null || songs.isEmpty()) {
            playSong(song)
            return
        }
        val at = (c.currentMediaItemIndex + 1).coerceIn(0, songs.size)
        c.addMediaItem(at, mediaItem(song))
        songs = songs.toMutableList().apply { add(at, song) }
        _state.update { it.copy(queue = songs, currentIndex = c.currentMediaItemIndex) }
        persist()
    }

    fun addToQueue(song: Song) {
        val c = controller
        if (c == null || songs.isEmpty()) {
            playSong(song)
            return
        }
        c.addMediaItem(mediaItem(song))
        songs = songs + song
        _state.update { it.copy(queue = songs) }
        persist()
    }

    fun removeAt(index: Int) {
        val c = controller ?: return
        if (index !in songs.indices) return
        c.removeMediaItem(index)
        songs = songs.toMutableList().apply { removeAt(index) }
        _state.update {
            it.copy(
                queue = songs,
                currentIndex = c.currentMediaItemIndex.coerceAtLeast(0),
                current = songs.getOrNull(c.currentMediaItemIndex),
            )
        }
        persist()
    }

    fun move(from: Int, to: Int) {
        listening.generated.clear()
        val c = controller ?: return
        if (from !in songs.indices || to !in songs.indices || from == to) return
        c.moveMediaItem(from, to)
        val mutable = songs.toMutableList()
        val item = mutable.removeAt(from)
        mutable.add(to, item)
        songs = mutable
        _state.update { it.copy(queue = songs, currentIndex = c.currentMediaItemIndex.coerceAtLeast(0)) }
        persist()
    }

    fun seekToQueueIndex(index: Int) {
        val c = controller ?: return
        if (index !in songs.indices) return
        c.seekToDefaultPosition(index)
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        c.play()
        syncState()
        persist()
    }

    fun togglePlayPause() {
        val c = controller
        if (c == null || !c.isConnected || c.mediaItemCount == 0) {
            val snapshot = _state.value
            val saved = songs.ifEmpty { snapshot.queue }
            if (saved.isNotEmpty()) {
                start(saved, snapshot.currentIndex.coerceIn(0, saved.lastIndex), snapshot.positionMs)
            } else connect()
            return
        }
        val wasPlaying = c.isPlaying
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
        if (wasPlaying != c.isPlaying || inJam) {
            postJamControl(songId = null, isPlaying = c.playWhenReady, positionSec = c.currentPosition / 1000.0)
        }
    }

    fun next() {
        val c = controller ?: return
        val current = _state.value.current
        if (c.hasNextMediaItem() || (settings.autoplay.value && !offline && current?.youtubeId == null)) {
            listening.progress(c.currentPosition, c.duration)
            listening.finish(true)
            if (!inJam && !c.shuffleModeEnabled) {
                val at = c.currentMediaItemIndex
                com.groove.music.data.alternative(songs, at, listening.skipped, listening.generated)?.let { from ->
                    c.moveMediaItem(from, at+1)
                    songs = songs.toMutableList().apply { add(at+1, removeAt(from)) }
                    syncState()
                }
            }
        }
        if (current != null && current.youtubeId == null && c.currentPosition < 10_000) {
            if (!offline) scope.launch { api.signal(current.id, "skip") }
        }
        if (c.hasNextMediaItem()) {
            val recovering = c.playerError != null
            c.seekToNext()
            if (recovering) { c.prepare(); c.play() }
        }
        else if (settings.autoplay.value && !inJam) scope.launch { extendRadio(resume = true) }
        persist()
    }

    fun previous() {
        val c = controller ?: return
        if (c.playerError != null && c.hasPreviousMediaItem()) {
            c.seekToPreviousMediaItem()
            c.prepare()
            c.play()
        } else if (c.currentPosition > 3000) c.seekTo(0)
        else c.seekToPrevious()
        persist()
    }

    /** A replaced file may have a different container and byte offsets. Reopen at the same time. */
    internal fun onDownloadReplaced(id: String) {
        val c = controller ?: return
        if (c.currentMediaItem?.mediaId != id || songs.getOrNull(c.currentMediaItemIndex)?.id != id) return
        val position = c.currentPosition.coerceAtLeast(0L)
        val index = c.currentMediaItemIndex
        val resume = c.playWhenReady
        c.stop()
        c.setMediaItems(songs.map(::mediaItem), index, position)
        c.prepare()
        c.playWhenReady = resume
    }

    fun seekTo(positionMs: Long) {
        val c = controller ?: return
        val target = positionMs.coerceAtLeast(0)
        c.seekTo(target)
        _state.update { it.copy(positionMs = target) }
        postJamControl(songId = null, isPlaying = c.playWhenReady, positionSec = target / 1000.0)
        persist()
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2f)
        settings.setPlaybackSpeed(clamped)
        controller?.setPlaybackSpeed(clamped)
        _state.update { it.copy(speed = clamped) }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun setSkipSilence(enabled: Boolean) {
        settings.setSkipSilence(enabled)
        PlaybackService.activePlayer?.skipSilenceEnabled = enabled
    }

    fun toggleLike(song: Song) {
        if (offline) return
        val target = !song.liked
        updateSong(song.id) { it.copy(liked = target) }
        scope.launch {
            runCatching { api.like(song, target) }.onFailure {
                updateSong(song.id) { it.copy(liked = !target) }
                _state.update { it.copy(error = it.error ?: "Couldn’t update your library") }
            }
        }
    }

    private fun updateSong(songId: String, transform: (Song) -> Song) {
        songs = songs.map { if (it.id == songId) transform(it) else it }
        _state.update { state ->
            state.copy(
                queue = state.queue.map { if (it.id == songId) transform(it) else it },
                current = state.current?.let { if (it.id == songId) transform(it) else it },
            )
        }
        persist()
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun clear() {
        autoplayRequests.changeTrack()
        listening.finish(false)
        listening.generated.clear()
        pending = null
        setSleepTimer(SleepTimer.Off)
        clearedQueue = null
        playlistRequest.value = null
        jam.value = null
        val c = controller
        runCatching {
            c?.stop()
            c?.clearMediaItems()
        }
        songs = emptyList()
        lastCountedId = null
        previousMediaId = null
        syncJob?.cancel()
        uploadedQueue = null
        uploadedId = null
        saveJob?.cancel()
        savedSnapshot = null
        settings.clearPlayerState()
        _state.value = PlayerUiState(speed = settings.playbackSpeed.value, connected = c != null)
    }

    private fun maybeCountPlay() {
        val c = controller ?: return
        if (!c.isPlaying) return
        val song = _state.value.current ?: return
        if (!inJam) listening.start(song, c.currentPosition)
        if (offline || lastCountedId == song.id) return
        lastCountedId = song.id
        scope.launch {
            if (song.youtubeId == null) api.recordPlay(song.id)
            else runCatching { api.change("play", song) }
        }
    }

    private fun syncState() {
        val c = controller ?: return
        val index = c.currentMediaItemIndex.coerceIn(0, (songs.size - 1).coerceAtLeast(0))
        val current = songs.getOrNull(index)
        _state.update {
            it.copy(
                connected = true,
                current = current,
                queue = songs,
                currentIndex = index,
                isPlaying = c.isPlaying,
                isBuffering = c.playbackState == Player.STATE_BUFFERING,
                shuffle = c.shuffleModeEnabled,
                repeatMode = c.repeatMode,
                durationMs = current?.durationMs ?: 0L,
            )
        }
    }

    private fun syncProgress() {
        val c = controller ?: return
        val deadline = timer.value as? SleepTimer.Deadline
        if (deadline != null && deadline.remainingSeconds(android.os.SystemClock.elapsedRealtime()) == 0L) {
            setSleepTimer(SleepTimer.Off)
            c.pause()
        }
        val duration = c.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: _state.value.current?.durationMs ?: 0L
        val position = c.currentPosition.coerceAtLeast(0L)
        if (c.isPlaying && !inJam) listening.progress(position, duration)
        _state.update {
            it.copy(
                isPlaying = c.isPlaying,
                isBuffering = c.playbackState == Player.STATE_BUFFERING,
                positionMs = position,
                durationMs = duration,
                shuffle = c.shuffleModeEnabled,
                repeatMode = c.repeatMode,
                speed = c.playbackParameters.speed,
            )
        }
        val now = System.currentTimeMillis()
        if (c.isPlaying) {
            val index = c.currentMediaItemIndex
            if (settings.autoplay.value && autoplayRequests.canPrefetch && !manualRadioLoading &&
                !offline && !inJam && songs.isNotEmpty() && songs.getOrNull(index)?.youtubeId == null &&
                timer.value != SleepTimer.TrackEnd && songs !== clearedQueue &&
                !c.hasNextMediaItem() && duration > 0 && position > duration - 15_000
            ) {
                scope.launch { extendRadio(resume = false) }
            }
            if (now - lastPersistAt > 5000) {
                lastPersistAt = now
                persist()
            }
        }
    }

    fun resumeShared(list: List<Song>, index: Int, position: Long) {
        if (index in list.indices) start(list, index, position)
    }

    /* ---- Jam ---- */

    fun enterJam(id: String, name: String, isHost: Boolean) {
        listening.finish(false)
        listening.generated.clear()
        setSleepTimer(SleepTimer.Off)
        jam.value = JamSession(id, name, isHost)
    }

    fun exitJam() {
        jam.value = null
    }

    /**
     * Apply one polled jam state. The host mirrors shared-queue additions into
     * the local queue (so auto-advance flows through them); participants follow
     * the host's playback with drift correction.
     */
    fun syncJamState(state: JamState) {
        val session = jam.value ?: return
        val c = controller ?: return
        if (session.isHost) {
            val missing = JamSync.hostQueueAdditions(songs.map { it.id }.toSet(), state)
            if (missing.isEmpty()) return
            c.addMediaItems(missing.map(::mediaItem))
            songs = songs + missing
            _state.update { it.copy(queue = songs) }
            persist()
            return
        }
        when (val action = JamSync.decide(c.currentMediaItem?.mediaId, c.isPlaying, c.currentPosition.coerceAtLeast(0), state)) {
            JamSyncAction.Pause -> c.pause()
            is JamSyncAction.Load -> start(listOf(action.song), 0, action.positionMs, action.play)
            is JamSyncAction.Seek -> c.seekTo(action.positionMs)
            JamSyncAction.Play -> {
                if (c.playbackState == Player.STATE_IDLE || c.playbackState == Player.STATE_ENDED) c.prepare()
                c.play()
            }
            JamSyncAction.Nothing -> {}
        }
    }

    /** Host-only: publish playback state to the jam. Best-effort. */
    private fun postJamControl(songId: String?, isPlaying: Boolean, positionSec: Double? = null) {
        val session = jam.value ?: return
        if (!session.isHost || offline) return
        scope.launch { runCatching { api.jamControl(session.id, songId, isPlaying, positionSec) } }
    }

    private var saveJob: kotlinx.coroutines.Job? = null
    private var savedSnapshot: SavedPlayerState? = null
    private var syncJob: kotlinx.coroutines.Job? = null
    private var lastUpload = 0L
    private var uploadedQueue: List<Song>? = null
    private var uploadedId: String? = null
    private var uploadedPlaying = false

    private fun persist() {
        if (switching || (offline && songs.isEmpty())) return
        // Jam participants follow the host — keep their own queue untouched.
        val activeJam = jam.value
        if (activeJam != null && !activeJam.isHost) return
        val c = controller
        val state = _state.value
        val saved = SavedPlayerState(
            queue = songs,
            currentId = state.current?.id,
            positionMs = c?.currentPosition?.coerceAtLeast(0L) ?: state.positionMs,
        )
        saveJob?.cancel()
        if (savedSnapshot?.queue === saved.queue && savedSnapshot?.currentId == saved.currentId) {
            settings.savePosition(saved.positionMs)
        } else {
            saveJob = scope.launch {
                val encoded = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    runCatching { json.encodeToString(SavedPlayerState.serializer(), saved) }.getOrNull()
                }
                if (encoded != null) {
                    settings.savePlayerState(encoded)
                    savedSnapshot = saved
                }
            }
        }
        if (offline) return
        val token = container.session.token() ?: return
        // Buffering is not a pause. Avoid uploading the entire queue on
        // each rebuffer and competing with the next audio range.
        if (c?.playWhenReady == true && c.playbackState == Player.STATE_BUFFERING) {
            syncJob?.cancel()
            return
        }
        val active = c?.isPlaying == true
        if (songs.isEmpty() || (!active && uploadedId == null)) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (active && uploadedPlaying && uploadedQueue === songs && state.current?.id == uploadedId && now - lastUpload < 15000) return
        uploadedId = state.current?.id
        uploadedPlaying = active
        uploadedQueue = songs
        lastUpload = now
        syncJob?.cancel()
        syncJob = scope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(400)
            if (active) com.groove.music.data.PlaybackPriority.yieldForAudio(6_000)
            runCatching { api.saveQueue(saved.queue, state.currentIndex, saved.positionMs, active, token) }
        }
    }

    private suspend fun extendRadio(resume: Boolean) {
        if (offline || manualRadioLoading || inJam || songs === clearedQueue || timer.value == SleepTimer.TrackEnd) return
        val c = controller ?: return
        val current = _state.value.current ?: return
        if (songs.isEmpty() || current.youtubeId != null || c.hasNextMediaItem()) return
        val request = autoplayRequests.begin(resume) ?: return
        try {
            val picks = api.recommendations(
                limit = 10,
                exclude = songs.filter { it.youtubeId == null }.takeLast(100).map { it.id },
                seed = current.id,
            )
            if (!autoplayRequests.current(request) || c !== controller || !settings.autoplay.value ||
                offline || inJam || songs === clearedQueue || timer.value == SleepTimer.TrackEnd ||
                !c.playWhenReady || c.hasNextMediaItem() || current.id != _state.value.current?.id) return
            val existing = songs.map { it.id }.toSet()
            val fresh = picks.filter { it.id !in existing }
            if (fresh.isEmpty()) return
            val oldSize = songs.size
            listening.generated.addAll(fresh.map { it.id })
            c.addMediaItems(fresh.map(::mediaItem))
            songs = songs + fresh
            _state.update { it.copy(queue = songs) }
            if (request.resume) {
                c.seekToDefaultPosition(oldSize)
                c.prepare()
                c.play()
            }
            persist()
        } catch (_: Exception) {
            // Radio is best-effort; the current queue stays intact.
        } finally {
            autoplayRequests.finish(request)
        }
    }
}

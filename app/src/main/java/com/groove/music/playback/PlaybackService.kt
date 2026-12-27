package com.groove.music.playback

import android.app.NotificationManager
import android.app.PendingIntent
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.groove.music.GrooveApp
import com.groove.music.data.PlaybackPriority
import com.groove.music.MainActivity
import com.groove.music.R
import com.groove.music.data.YouTubeUnavailable

@UnstableApi
class PlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    private var recovery: Job? = null
    private val foreground = object : DefaultLifecycleObserver {
        override fun onResume(owner: LifecycleOwner) = checkPlaybackNotification()
    }

    private fun checkPlaybackNotification() {
        val exo = player ?: return
        val session = mediaSession ?: return
        fun active() = mediaSession === session &&
            wantsPlaybackCard(exo.currentMediaItem != null, exo.playWhenReady, exo.playbackState)
        recovery?.cancel()
        if (!active()) return
        val manager = getSystemService(NotificationManager::class.java)
        recovery = lifecycleScope.launch {
            restorePlaybackCard(
                active = ::active,
                missing = {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            manager.getNotificationChannel(PLAYBACK_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE &&
                                manager.activeNotifications.none { it.id == PLAYBACK_ID && it.tag == null }
                        }.getOrDefault(false)
                    }
                },
                refresh = {
                    // Media3 removes the session if its notification controller disconnects.
                    // Reattach the same player without rebuilding its queue or restarting audio.
                    if (!isSessionAdded(session)) addSession(session)
                    triggerNotificationUpdate()
                },
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        val app = application as GrooveApp
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_AFTER_STOP_OR_ERROR)
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(PLAYBACK_CHANNEL)
                .setChannelName(R.string.playback_channel)
                .setNotificationId(PLAYBACK_ID)
                .build(),
        )
        val sources = DataSource.Factory {
            OfflineDataSource(app.container.downloads, app.container.api, app.connectivity) { app.container.settings.youtubeQuality.value }
        }
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingAlwaysEnabled(true)
        val manager = getSystemService(android.app.ActivityManager::class.java)
        val memory = android.app.ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        val constrained = manager.isLowRamDevice || memory.totalMem in 1L..(3L shl 30)
        val exo = ExoPlayer.Builder(this)
            .apply {
                setLoadControl(androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    // Refill before a slow origin or a stalled range can drain the reserve.
                    .setBufferDurationsMs(if (constrained) 32_000 else 45_000,
                        if (constrained) 55_000 else 75_000, 1_500, 5_000)
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .setTargetBufferBytes((if (constrained) 3 else 5) * 1024 * 1024)
                    .build())
            }
            .setMediaSourceFactory(DefaultMediaSourceFactory(sources, extractors)
                .setLoadErrorHandlingPolicy(object : DefaultLoadErrorHandlingPolicy() {
                    override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                        if (generateSequence<Throwable>(info.exception) { it.cause }.any { it is YouTubeUnavailable })
                            return C.TIME_UNSET
                        return super.getRetryDelayMsFor(info)
                    }
                }))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSkipSilenceEnabled(app.container.settings.skipSilence.value)
            .build()
        player = exo
        activePlayer = exo
        exo.pauseAtEndOfMediaItems = app.container.activePlayer()?.timer?.value == SleepTimer.TrackEnd
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val controls = PlaybackControls(app, pendingIntent)
        mediaSession = MediaSession.Builder(this, exo)
            .setCallback(controls)
            .setMediaButtonPreferences(controls.buttons)
            .setSessionActivity(pendingIntent)
            .build()
        addSession(requireNotNull(mediaSession))

        ProcessLifecycleOwner.get().lifecycle.addObserver(foreground)

        fun refreshControls() {
            val session = mediaSession ?: return
            val notification = session.mediaNotificationControllerInfo ?: return
            session.setMediaButtonPreferences(notification, controls.buttonsFor(exo.currentMediaItem?.mediaId))
        }
        fun updateReserve() {
            PlaybackPriority.observe(exo.isPlaying,
                exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING,
                exo.totalBufferedDuration, exo.playbackParameters.speed)
        }
        // Buffered duration can fall without a state transition. Sample on the
        // player thread, only during playback, even with the activity closed.
        var reserveJob: Job? = null
        // The app controller can publish its optimistic queue before ExoPlayer receives it.
        exo.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                updateReserve()
                if (player.isPlaying && reserveJob == null) {
                    reserveJob = lifecycleScope.launch {
                        while (activePlayer === exo && exo.isPlaying) {
                            kotlinx.coroutines.delay(1000)
                            if (activePlayer === exo) updateReserve()
                        }
                    }
                } else if (!player.isPlaying) {
                    reserveJob?.cancel()
                    reserveJob = null
                }
                if (events.containsAny(
                        Player.EVENT_PLAY_WHEN_READY_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                    )
                ) checkPlaybackNotification()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
                    app.container.activePlayer()?.endOfTrackPause()
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                refreshControls()
            }
        })
        // Media3 owns position and transport updates. Only rebuild custom buttons on meaningful changes.
        lifecycleScope.launch {
            val track = app.container.player.state.map { it.current?.let { song -> song.id to song.liked } }
            combine(track.distinctUntilChanged(), app.container.connectivity.mode.map { it.offline }.distinctUntilChanged()) {
                current, offline -> current to offline
            }.collect { refreshControls() }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        if ((application as GrooveApp).container.settings.stopMusicOnTaskClear.value ||
            player?.currentMediaItem == null) {
            pauseAllPlayersAndStopSelf()
        }
        // Keep a paused session resumable while Android allows the service to remain alive.
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(foreground)
        recovery?.cancel()
        mediaSession?.run {
            release()
            this@PlaybackService.player?.release()
        }
        val released = player
        mediaSession = null
        player = null
        if (activePlayer === released) {
            activePlayer = null
            PlaybackPriority.observe(false, false, 0, 1f)
        }
        super.onDestroy()
    }

    companion object {
        private const val PLAYBACK_CHANNEL = "groove_playback"
        private const val PLAYBACK_ID = 1001

        @Volatile
        var activePlayer: ExoPlayer? = null
            private set
    }
}

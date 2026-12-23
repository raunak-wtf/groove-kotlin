package com.groove.music.playback

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.groove.music.GrooveApp
import com.groove.music.R

@UnstableApi
internal class PlaybackControls(
    private val app: GrooveApp,
    private val openApp: PendingIntent,
) : MediaSession.Callback {
    private val add = SessionCommand("com.groove.music.ADD_TO_PLAYLIST", Bundle.EMPTY)
    private val like = SessionCommand("com.groove.music.TOGGLE_LIKE", Bundle.EMPTY)
    val buttons = listOf(
        CommandButton.Builder(CommandButton.ICON_PREVIOUS)
            .setPlayerCommand(Player.COMMAND_SEEK_TO_PREVIOUS)
            .setSlots(CommandButton.SLOT_BACK)
            .setDisplayName("Previous")
            .build(),
        CommandButton.Builder(CommandButton.ICON_NEXT)
            .setPlayerCommand(Player.COMMAND_SEEK_TO_NEXT)
            .setSlots(CommandButton.SLOT_FORWARD)
            .setDisplayName("Next")
            .build(),
    )
    private val playlist = CommandButton.Builder(CommandButton.ICON_PLAYLIST_ADD)
        .setSessionCommand(add)
        .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
        .setDisplayName("Add to playlist")
        .build()

    fun buttonsFor(mediaId: String?): List<CommandButton> {
        if (mediaId == null || app.container.connectivity.offline) return buttons
        val state = app.container.player.state.value
        val song = state.current?.takeIf { it.id == mediaId } ?: state.queue.find { it.id == mediaId }
        val liked = song?.liked == true
        val heart = CommandButton.Builder(
            if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED
        ).setSessionCommand(like)
            .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .setDisplayName(if (liked) "Unlike" else "Like")
            .build()
        return buttons + heart + playlist
    }

    override fun onConnectAsync(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.ConnectionResult> {
        if (!session.isMediaNotificationController(controller)) return super.onConnectAsync(session, controller)
        // Media3 1.11's deprecated super.onConnect returns an empty sentinel, including no timeline access.
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
            .add(add).add(like).build()
        val result = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
            .setAvailableSessionCommands(commands)
            .setMediaButtonPreferences(buttonsFor(session.player.currentMediaItem?.mediaId))
            .build()
        return Futures.immediateFuture(result)
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        if ((customCommand != add && customCommand != like) || !session.isMediaNotificationController(controller)) {
            return super.onCustomCommand(session, controller, customCommand, args)
        }
        if (app.container.connectivity.offline) return Futures.immediateFuture(
            SessionResult(androidx.media3.session.SessionError.ERROR_INVALID_STATE))
        val playback = app.container.player
        val song = playback.state.value.queue.firstOrNull {
            it.id == session.player.currentMediaItem?.mediaId
        } ?: return Futures.immediateFuture(
            SessionResult(androidx.media3.session.SessionError.ERROR_INVALID_STATE),
        )
        if (customCommand == like) {
            playback.toggleLike(song)
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        playback.playlistRequest.value = song
        if (!ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED)
        ) {
            val notification = NotificationCompat.Builder(app, "groove_playback")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Choose a playlist in Groove")
                .setContentText(song.title)
                .setContentIntent(openApp)
                .setSilent(true)
                .setAutoCancel(true)
                .setTimeoutAfter(60000)
                .build()
            app.getSystemService(NotificationManager::class.java).notify(1002, notification)
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }
}

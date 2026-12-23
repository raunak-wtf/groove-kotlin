package com.groove.music.playback

import android.app.Notification
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.groove.music.R
import java.util.Locale

@UnstableApi
internal class GrooveNotificationProvider(
    private val context: Context,
    notificationIdProvider: DefaultMediaNotificationProvider.NotificationIdProvider,
    channelId: String,
    channelNameResourceId: Int,
) : MediaNotification.Provider {
    private val defaultProvider = DefaultMediaNotificationProvider(
        context,
        notificationIdProvider,
        channelId,
        channelNameResourceId,
    ).apply {
        setSmallIcon(R.drawable.ic_launcher_foreground)
    }

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        val mediaNotification = defaultProvider.createNotification(
            mediaSession,
            customLayout,
            actionFactory,
            onNotificationChangedCallback,
        )
        if (Build.VERSION.SDK_INT < 36) return mediaNotification
        return runCatching {
            val player = mediaSession.player
            val original = mediaNotification.notification
            val builder = Notification.Builder.recoverBuilder(context, original)
            builder.setOngoing(true)
            builder.setCategory(Notification.CATEGORY_TRANSPORT)
            builder.setColorized(false)
            builder.setSmallIcon(R.drawable.ic_launcher_foreground)
            invokeBoolean(builder, "setRequestPromotedOngoing", true, "android.requestPromotedOngoing")

            val durationMs = player.duration
            val positionMs = player.currentPosition.coerceAtLeast(0L)
            val time = if (durationMs != C.TIME_UNSET && durationMs > 0) {
                val total = durationMs / 1000
                String.format(Locale.getDefault(), "%d:%02d", total / 60, total % 60)
            } else {
                null
            }
            val playing = player.playWhenReady && player.playbackState == Player.STATE_READY
            if (playing) {
                invokeText(builder, "setShortCriticalText", time ?: context.getString(R.string.playback_channel))
                if (durationMs != C.TIME_UNSET && durationMs > 0) {
                    builder.setWhen(System.currentTimeMillis() + (durationMs - positionMs).coerceAtLeast(0L))
                    builder.setUsesChronometer(true)
                    invokeBoolean(builder, "setChronometerCountDown", true, "android.chronometerCountDown")
                } else {
                    builder.setWhen(System.currentTimeMillis())
                    builder.setShowWhen(true)
                }
            } else {
                invokeText(builder, "setShortCriticalText", time ?: "Paused")
                builder.setShowWhen(false)
                builder.setUsesChronometer(false)
            }
            val updated = builder.build()
            val token = if (Build.VERSION.SDK_INT >= 33) {
                original.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, android.media.session.MediaSession.Token::class.java)
            } else {
                @Suppress("DEPRECATION")
                original.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION)
            }
            if (token != null) updated.extras.putParcelable(Notification.EXTRA_MEDIA_SESSION, token)
            MediaNotification(mediaNotification.notificationId, updated)
        }.getOrElse { mediaNotification }
    }

    override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean =
        defaultProvider.handleCustomCommand(session, action, extras)

    override fun getNotificationChannelInfo(): MediaNotification.Provider.NotificationChannelInfo =
        defaultProvider.notificationChannelInfo

    private fun invokeBoolean(
        builder: Notification.Builder,
        name: String,
        value: Boolean,
        fallbackExtra: String,
    ) {
        runCatching {
            Notification.Builder::class.java
                .getMethod(name, Boolean::class.javaPrimitiveType)
                .invoke(builder, value)
        }.onFailure {
            builder.extras.putBoolean(fallbackExtra, value)
        }
    }

    private fun invokeText(builder: Notification.Builder, name: String, value: String) {
        runCatching {
            Notification.Builder::class.java
                .getMethod(name, CharSequence::class.java)
                .invoke(builder, value)
        }.onFailure {
            builder.extras.putCharSequence("android.shortCriticalText", value)
        }
    }
}

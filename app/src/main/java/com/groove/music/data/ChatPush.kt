package com.groove.music.data

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.Context
import android.content.BroadcastReceiver
import android.net.Uri
import java.util.UUID
import android.content.pm.PackageManager
import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.groove.music.GrooveApp
import com.groove.music.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

internal object ChatPush {
    const val OPEN = "com.groove.music.OPEN_INBOX"
    @Volatile var visibleThread: String? = null
    val openThread = MutableStateFlow<String?>(null)

    fun handleTap(intent: Intent, app: GrooveApp) {
        if (intent.action != OPEN) return
        val owner = app.container.session.session.value?.user?.id ?: return
        if (intent.getStringExtra("recipient") != owner) return
        openThread.value = intent.getStringExtra("thread")?.takeIf(::validId)
    }

    fun clear(context: Context, thread: String? = null) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (thread != null) manager.cancel("chat/$thread", 320)
        else manager.activeNotifications.filter { it.id == 320 && (it.tag == "chat" || it.tag?.startsWith("chat/") == true) }
            .forEach { manager.cancel(it.tag, it.id) }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun register(app: GrooveApp, fresh: String? = null) {
        if (FirebaseApp.getApps(app).isEmpty() || app.connectivity.offline) return
        val session = app.container.session.token() ?: return
        fun submit(token: String) {
            scope.launch {
                for (wait in listOf(0L, 5000L, 30000L)) {
                    delay(wait)
                    if (app.container.session.token() != session || app.connectivity.offline) break
                    try {
                        app.container.api.registerPush(token, session)
                        break
                    } catch (e: ApiException) {
                        if (e.status in 400..499) break
                    }
                }
            }
        }
        if (fresh != null) submit(fresh)
        else FirebaseMessaging.getInstance().token.addOnSuccessListener { submit(it) }
    }
}

class ChatMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) = ChatPush.register(application as GrooveApp, token)

    override fun onMessageReceived(message: RemoteMessage) {
        val app = application as GrooveApp
        val account = app.container.session.session.value?.user?.id ?: return
        if (!acceptPush(account, message.data, app.connectivity.offline)) return
        val alert = parseAlert(message.data) ?: return
        val thread = alert.thread
        if (ChatPush.visibleThread == thread) return
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("chat", "Chat messages", NotificationManager.IMPORTANCE_DEFAULT))
        val quiet = PlaybackPriority.active
        val channel = if (quiet) "chat_during_playback" else "chat"
        if (quiet) {
            if (manager.getNotificationChannel("chat")?.importance == NotificationManager.IMPORTANCE_NONE) return
            manager.createNotificationChannel(NotificationChannel(channel, "Chat during music", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
            })
        }
        val tag = "chat/$thread"
        val active = manager.activeNotifications.firstOrNull { it.tag == tag }
        if ((active?.notification?.extras?.getLong("stamp") ?: 0L) >= alert.stamp) return
        val uri = Uri.parse("groove://chat/$thread/${alert.message}")
        fun Intent.identify() = setData(uri).putExtra("recipient", account).putExtra("thread", thread)
            .putExtra("message", alert.message)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val tap = PendingIntent.getActivity(this, 320,
            Intent(this, MainActivity::class.java).setAction(ChatPush.OPEN).identify(), flags)
        val read = PendingIntent.getBroadcast(this, 320, Intent(this, ChatReadReceiver::class.java).identify(), flags)
        val hidden = Notification.Builder(this, channel).setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle("Groove Chat").setContentText("New messages").build()
        val extras = android.os.Bundle().apply {
            putLong("stamp", alert.stamp)
            putString("latest", alert.message)
        }
        manager.notify(tag, 320, Notification.Builder(this, channel)
            .setOnlyAlertOnce(quiet)
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentTitle("Groove Chat").setContentText(alert.title)
            .setStyle(Notification.BigTextStyle().bigText(alert.title))
            .addExtras(extras).setPublicVersion(hidden)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(null, "Open chat", tap).build())
            .addAction(Notification.Action.Builder(null, "Mark as read", read).build())
            .setAutoCancel(true).setContentIntent(tap).build())
    }
}

private fun validId(value: String) = runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

internal data class ChatAlert(val thread: String, val message: String, val stamp: Long, val title: String)

internal fun parseAlert(data: Map<String, String>): ChatAlert? {
    val thread = data["thread"]?.takeIf(::validId) ?: return null
    val message = data["message"]?.takeIf(::validId) ?: return null
    val stamp = data["stamp"]?.toLongOrNull()?.takeIf { it > 0 } ?: return null
    val count = data["unread"]?.toIntOrNull()?.takeIf { it > 0 } ?: return null
    val name = data["sender"].orEmpty().filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
        .trim().take(64).ifBlank { "someone" }
    val prefix = when (count) {
        1 -> "New message"
        2, 3 -> "$count messages"
        else -> "4+ messages"
    }
    return ChatAlert(thread, message, stamp, "$prefix from $name")
}

class ChatReadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as GrooveApp
        val session = app.container.session.session.value ?: return
        if (intent.getStringExtra("recipient") != session.user.id || app.connectivity.offline) return
        val thread = intent.getStringExtra("thread")?.takeIf(::validId) ?: return
        val message = intent.getStringExtra("message")?.takeIf(::validId) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.api.markNotificationRead(thread, message, session.token)
                val manager = app.getSystemService(NotificationManager::class.java)
                if (manager.activeNotifications.any { it.tag == "chat/$thread" && it.notification.extras.getString("latest") == message })
                    ChatPush.clear(app, thread)
            } catch (_: java.io.IOException) {
                // Keep the notification available for retry.
            } finally {
                pending.finish()
            }
        }
    }
}

internal fun acceptPush(account: String, data: Map<String, String>, offline: Boolean) =
    !offline && data["kind"] == "chat" && data["recipient"] == account

package com.groove.music.data

import android.Manifest
import android.app.*
import android.content.Intent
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
    @Volatile var inChat = false
    val openInbox = MutableStateFlow(false)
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
        if (ChatPush.inChat || !acceptPush(account, message.data, app.connectivity.offline)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("chat", "Chat messages", NotificationManager.IMPORTANCE_DEFAULT))
        val intent = Intent(this, MainActivity::class.java).setAction(ChatPush.OPEN)
        val tap = PendingIntent.getActivity(this, 320, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify("chat", 320, Notification.Builder(this, "chat")
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle("Groove Chat")
            .setContentText("You have new messages")
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true).setContentIntent(tap).build())
    }
}

internal fun acceptPush(account: String, data: Map<String, String>, offline: Boolean) =
    !offline && data["kind"] == "chat" && data["recipient"] == account

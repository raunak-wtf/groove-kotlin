package com.groove.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.groove.music.ui.GrooveRoot

class MainActivity : ComponentActivity() {
    internal val gameInvite = kotlinx.coroutines.flow.MutableStateFlow<com.groove.music.data.GameLink?>(null)

    private fun handleGame(intent: android.content.Intent) {
        val url = when (intent.action) {
            android.content.Intent.ACTION_VIEW -> intent.dataString
            android.content.Intent.ACTION_SEND -> intent.getStringExtra(android.content.Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        gameInvite.value = url.take(2048).split(Regex("\\s+")).firstNotNullOfOrNull {
            com.groove.music.data.GameLink.parse(it)
        } ?: return
    }

    override fun onStart() {
        super.onStart()
        (application as GrooveApp).container.activePlayer()?.connect()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleGame(intent)
        com.groove.music.data.ChatPush.handleTap(intent, application as GrooveApp)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) com.groove.music.data.ChatPush.handleTap(intent, application as GrooveApp)
        if (savedInstanceState == null) handleGame(intent)
        setContent { GrooveRoot() }
        if (savedInstanceState == null) {
            com.groove.music.data.UpdateCheckWorker.schedule(applicationContext)
        }
    }
}

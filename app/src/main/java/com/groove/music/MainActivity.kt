package com.groove.music

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.groove.music.data.ChatPush
import com.groove.music.ui.GrooveRoot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    internal val gameInvite = kotlinx.coroutines.flow.MutableStateFlow<com.groove.music.data.GameLink?>(null)
    private var ready by mutableStateOf(false)
    private var pendingChat: Intent? = null

    private fun handleLaunch(intent: Intent) {
        if (intent.action == ChatPush.OPEN) {
            if (ready) ChatPush.handleTap(intent, application as GrooveApp) else pendingChat = intent
            return
        }
        val url = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        gameInvite.value = url.take(2048).split(Regex("\\s+")).firstNotNullOfOrNull {
            com.groove.music.data.GameLink.parse(it)
        } ?: return
    }

    override fun onStart() {
        super.onStart()
        if (ready) (application as GrooveApp).container.activePlayer()?.connect()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunch(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { !ready }
        if (savedInstanceState == null) handleLaunch(intent)
        val app = application as GrooveApp
        lifecycleScope.launch {
            // Only local state gates the first frame. The session uses Android Keystore
            // and opening the download index checks each file on disk.
            val container = withContext(Dispatchers.IO) {
                val container = app.container
                app.updater
                if (container.session.token() != null) container.downloads
                container
            }
            pendingChat?.let { ChatPush.handleTap(it, app) }
            pendingChat = null
            ready = true
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) container.activePlayer()?.connect()
        }
        setContent { if (ready) GrooveRoot() }
        if (savedInstanceState == null) {
            com.groove.music.data.UpdateCheckWorker.schedule(applicationContext)
        }
    }
}

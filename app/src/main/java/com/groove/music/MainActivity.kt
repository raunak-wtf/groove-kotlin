package com.groove.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.groove.music.ui.GrooveRoot

class MainActivity : ComponentActivity() {
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.action == com.groove.music.data.ChatPush.OPEN)
            com.groove.music.data.ChatPush.openInbox.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent.action == com.groove.music.data.ChatPush.OPEN)
            com.groove.music.data.ChatPush.openInbox.value = true
        setContent { GrooveRoot() }
        if (savedInstanceState == null) {
            com.groove.music.data.UpdateCheckWorker.schedule(applicationContext)
        }
    }
}

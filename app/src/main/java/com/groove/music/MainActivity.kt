package com.groove.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.groove.music.ui.GrooveRoot

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        (application as GrooveApp).container.activePlayer()?.connect()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        com.groove.music.data.ChatPush.handleTap(intent, application as GrooveApp)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) com.groove.music.data.ChatPush.handleTap(intent, application as GrooveApp)
        setContent { GrooveRoot() }
        if (savedInstanceState == null) {
            com.groove.music.data.UpdateCheckWorker.schedule(applicationContext)
        }
    }
}

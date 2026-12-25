package com.groove.music.ui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.groove.music.GrooveApp
import com.groove.music.data.GameLink
import com.groove.music.ui.theme.GrooveTheme
import kotlinx.serialization.json.Json

private const val CHROME = "com.android.chrome"
internal fun chromeAvailable(context: Context) = runCatching {
    context.packageManager.getApplicationInfo(CHROME, 0).enabled
}.getOrDefault(false)

internal fun chromePreferred(context: Context) = chromeAvailable(context) &&
    context.getSharedPreferences("games_options", Context.MODE_PRIVATE).getBoolean("chrome", true)

internal fun GameSession.activeRoom(currentUrl: String?): String? {
    if (solo) return null
    if (currentUrl.isNullOrBlank()) return room
    return GameLink.parse(currentUrl)?.takeIf { it.slug == game.slug }?.room
}

/** Chrome runs games with its own engine. The embedded player remains available
 * on devices without Chrome and for anyone who prefers integrated controls. */
class GameActivity : ComponentActivity() {
    companion object {
        internal fun intent(context: Context, session: GameSession, userId: String) =
            Intent(context, GameActivity::class.java)
                .putExtra("game", Json.encodeToString(session))
                .putExtra("account", userId)
    }

    private val tab = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { finish() }
    private var inChrome = false

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("inChrome", inChrome)
        super.onSaveInstanceState(outState)
    }

    private fun launchChrome(session: GameSession, owner: String, name: String): Boolean {
        val url = session.game.launch(name, session.room, session.solo)
        // Chrome fills in the current URL when opening controls. Only the validated
        // room code is read back. The activity and account are fixed by Groove.
        val action = intent(this, session, owner).putExtra("tools", true)
            .setAction("com.groove.music.GAME_TOOLS")
        val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val tools = PendingIntent.getActivity(this, 4702, action, PendingIntent.FLAG_CANCEL_CURRENT or mutable)
        val icon = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
        Canvas(icon).drawText("♫", 36f, 56f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 58f
            textAlign = Paint.Align.CENTER
        })
        val launch = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(0xff211c55.toInt()).build())
            .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
            .setActionButton(icon, "Groove controls", tools, true)
            .addMenuItem(if (session.solo) "Groove music" else "Music and invitations", tools)
            .build().intent.setPackage(CHROME).setData(Uri.parse(url))
        return try {
            tab.launch(launch)
            true
        } catch (_: android.content.ActivityNotFoundException) { false }
        catch (_: SecurityException) { false }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val tools = intent.getBooleanExtra("tools", false)
        if (tools) setTheme(android.R.style.Theme_Translucent_NoTitleBar)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val session = runCatching {
            Json.decodeFromString<GameSession>(intent.getStringExtra("game").orEmpty())
        }.getOrNull() ?: return finish()
        val owner = intent.getStringExtra("account") ?: return finish()
        val app = (application as GrooveApp).container
        val initial = app.session.session.value?.user?.takeIf { it.id == owner } ?: return finish()
        val sharing = getSharedPreferences("games_options", MODE_PRIVATE).getBoolean("presence-$owner", false)
        inChrome = savedInstanceState?.getBoolean("inChrome") == true
        if (!tools && savedInstanceState == null && chromePreferred(this)) {
            inChrome = launchChrome(session, owner, initial.name)
        }
        setContent {
            val account by app.session.session.collectAsState()
            val user = account?.user
            if (user == null || user.id != owner) {
                LaunchedEffect(Unit) { finish() }
                return@setContent
            }
            val ui by app.update.ui.state.collectAsState()
            CompositionLocalProvider(LocalGrooveContainer provides app, LocalUiOptions provides ui.options) {
                GrooveTheme("dark") {
                    when {
                        tools -> {
                            val room = session.activeRoom(intent.dataString)
                            var invite by remember { mutableStateOf(false) }
                            AlertDialog(onDismissRequest = { finish() },
                                title = { Text(session.game.name) },
                                text = {
                                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PlayerControls()
                                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                            MusicPicker()
                                            Text("Choose music")
                                        }
                                        if (!session.solo) Button({ invite = true }) { Text("Invite friends") }
                                    }
                                }, confirmButton = { TextButton({ finish() }) { Text("Back to game") } })
                            if (invite) GameInviteSheet(session, user, room) { invite = false }
                        }
                        inChrome -> GamePresence(session.game.slug, owner, sharing)
                        else -> GamePlayer(session, user, sharing) { finish() }
                    }
                }
            }
        }
    }
}

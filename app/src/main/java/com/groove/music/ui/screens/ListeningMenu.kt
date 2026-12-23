package com.groove.music.ui.screens

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.groove.music.data.Song
import com.groove.music.playback.PlayerController
import com.groove.music.playback.SleepTimer
import com.groove.music.ui.LocalOffline
import com.groove.music.ui.components.AddToPlaylistDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun ListeningMenu(song: Song, player: PlayerController, openQueue: () -> Unit) {
    val context = LocalContext.current
    val offline = LocalOffline.current
    val timer by player.timer.collectAsState()
    val jam by player.jam.collectAsState()
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var timerDialog by remember { mutableStateOf(false) }
    var playlist by remember(song.id) { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    fun notify(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    Box {
        IconButton(onClick = { menu = true }) {
            when {
                loading -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                timer != SleepTimer.Off -> Icon(Icons.Rounded.Bedtime, "Sleep timer active · More options",
                    tint = MaterialTheme.colorScheme.primary)
                else -> Icon(Icons.Rounded.MoreVert, "Listening options")
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (jam == null) {
                DropdownMenuItem(text = { Text("Sleep timer") },
                    leadingIcon = { Icon(Icons.Rounded.Bedtime, null) },
                    onClick = { menu = false; timerDialog = true })
                DropdownMenuItem(text = { Text(if (offline) "Offline song radio" else "Song radio") },
                    leadingIcon = { Icon(Icons.Rounded.Radio, null) }, enabled = !loading,
                    onClick = {
                        menu = false
                        loading = true
                        scope.launch {
                            try {
                                val count = player.queueRadio()
                                if (count > 0) {
                                    notify("Added $count radio picks")
                                    openQueue()
                                } else notify("No new picks for this queue")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                notify("Couldn’t load radio. Try again.")
                            } finally { loading = false }
                        }
                    })
            }
            if (!offline) DropdownMenuItem(text = { Text("Add to playlist") },
                leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                onClick = { menu = false; playlist = true })
            DropdownMenuItem(text = { Text("View queue") },
                leadingIcon = { Icon(Icons.Rounded.List, null) },
                onClick = { menu = false; openQueue() })
        }
    }
    if (playlist && !offline) AddToPlaylistDialog(song, { playlist = false }, ::notify)
    if (timerDialog && jam == null) {
        var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(timer) {
            while (timer is SleepTimer.Deadline) {
                now = SystemClock.elapsedRealtime()
                delay(1000)
            }
        }
        fun choose(value: SleepTimer) {
            player.setSleepTimer(value)
            timerDialog = false
        }
        AlertDialog(
            onDismissRequest = { timerDialog = false },
            icon = { Icon(Icons.Rounded.Bedtime, null) },
            title = { Text("Sleep timer") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(when (val value = timer) {
                        SleepTimer.Off -> "When should the music pause?"
                        SleepTimer.TrackEnd -> "Pausing at the end of the track"
                        is SleepTimer.Deadline -> value.remainingSeconds(now).let {
                            "Pausing in ${it / 60}:${(it % 60).toString().padStart(2, '0')}"
                        }
                    })
                    listOf(5, 10, 15, 30, 45, 60).chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { minutes ->
                                FilledTonalButton(
                                    onClick = { choose(SleepTimer.Deadline(SystemClock.elapsedRealtime() + minutes * 60000L)) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 2.dp)
                                ) { Text("$minutes min") }
                            }
                        }
                    }
                    Button(onClick = { choose(SleepTimer.TrackEnd) }, modifier = Modifier.fillMaxWidth()) {
                        Text("End of track")
                    }
                }
            },
            dismissButton = {
                if (timer != SleepTimer.Off) TextButton(onClick = { choose(SleepTimer.Off) }) { Text("Stop timer") }
            },
            confirmButton = { TextButton(onClick = { timerDialog = false }) { Text("Close") } }
        )
    }
}

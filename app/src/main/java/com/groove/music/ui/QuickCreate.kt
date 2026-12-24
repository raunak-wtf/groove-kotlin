package com.groove.music.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.People
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.groove.music.ui.screens.InviteNameDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Creation(val route: String, val title: String, val icon: ImageVector, val hint: String) {
    Blend("blend", "Blend", Icons.Rounded.People, "Invite friends to mix your favorite songs together."),
    Jam("jam", "Jam", Icons.Rounded.GraphicEq, "Host a listening session and share the invite code."),
    Playlist("playlist", "Playlist", Icons.AutoMirrored.Rounded.QueueMusic, "Save a collection of songs to your library."),
}

@Composable
internal fun QuickCreate(actions: List<String>, inPlayer: Boolean = false, open: (String) -> Unit) {
    val games = LocalGames.current
    val api = LocalGrooveContainer.current.api
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var selection by rememberSaveable { mutableStateOf<String?>(null) }

    Box {
        if (inPlayer) {
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "Create")
            }
        } else FloatingActionButton(
            onClick = { expanded = true },
            modifier = Modifier.size(48.dp),
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Create")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { route ->
                if (route == "games") {
                    DropdownMenuItem(
                        text = { Text("Games") },
                        leadingIcon = { Icon(Icons.Rounded.SportsEsports, null) },
                        onClick = { expanded = false; games.show() },
                    )
                    return@forEach
                }
                val action = Creation.entries.first { it.route == route }
                DropdownMenuItem(
                    text = { Text("Create ${action.title}") },
                    leadingIcon = { Icon(action.icon, contentDescription = null) },
                    onClick = {
                        expanded = false
                        selection = route
                    },
                )
            }
        }
    }

    val action = Creation.entries.find { it.route == selection } ?: return
    InviteNameDialog(
        title = "Create ${action.title}",
        fieldLabel = "${action.title} name",
        confirmLabel = if (action == Creation.Jam) "Start Jam" else "Create",
        hint = action.hint,
        onDismiss = { selection = null },
        onSubmit = { name, done ->
            scope.launch {
                try {
                    val id = when (action) {
                        Creation.Blend -> api.createBlend(name).id
                        Creation.Jam -> api.createJam(name).id
                        Creation.Playlist -> api.createPlaylist(name).id
                    }
                    selection = null
                    open("${action.route}/$id")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(context, e.message ?: "Couldn’t create ${action.title}", Toast.LENGTH_SHORT).show()
                } finally {
                    done()
                }
            }
        },
    )
}

package com.groove.music.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.groove.music.data.*
import com.groove.music.ui.LocalGrooveContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

internal val LocalOpenMusicRoom = staticCompositionLocalOf<(MusicRoom, String) -> Unit> {
    error("Music navigation unavailable")
}

@Composable
internal fun InviteCard(invite: MusicInvite, enabled: Boolean = true) {
    val api = LocalGrooveContainer.current.api
    val open = LocalOpenMusicRoom.current
    val scope = rememberCoroutineScope()
    var busy by remember(invite) { mutableStateOf(false) }
    var error by remember(invite) { mutableStateOf<String?>(null) }
    val jam = invite.room == MusicRoom.Jam
    Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (jam) Icons.Rounded.Headphones else Icons.Rounded.QueueMusic, null)
            Spacer(Modifier.width(8.dp))
            Text("Groove ${invite.room} · ${invite.code}", style = MaterialTheme.typography.labelLarge)
        }
        Text(invite.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (jam) "Listen in sync with the host" else "Build a playlist together",
            style = MaterialTheme.typography.bodySmall)
        FilledTonalButton(enabled = enabled && !busy, onClick = {
            busy = true
            error = null
            scope.launch {
                try {
                    val joined = if (jam) api.joinJam(invite.code) else api.joinBlend(invite.code)
                    open(invite.room, joined.id)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    error = if (e is ApiException && e.status == 404) "Invite expired or unavailable" else "Couldn’t join. Try again."
                } finally { busy = false }
            }
        }) { Text(if (busy) "Joining…" else "Join ${invite.room}") }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatMusicSheet(
    dismiss: () -> Unit,
    send: suspend (String) -> Unit,
) {
    val container = LocalGrooveContainer.current
    val api = container.api
    val open = LocalOpenMusicRoom.current
    val scope = rememberCoroutineScope()
    var room by remember { mutableStateOf(MusicRoom.Jam) }
    var busy by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { !busy || it != SheetValue.Hidden })
    ModalBottomSheet(onDismissRequest = { if (!busy) dismiss() }, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).imePadding()) {
            Text("Share music", style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MusicRoom.entries.forEach { kind ->
                    FilterChip(selected = room == kind, onClick = { room = kind }, enabled = !busy,
                        label = { Text(kind.name) })
                }
            }
            key(room) {
                var name by remember { mutableStateOf("") }
                var rooms by remember { mutableStateOf<List<ShareRoom>?>(null) }
                var error by remember { mutableStateOf<String?>(null) }
                var created by remember { mutableStateOf<ShareRoom?>(null) }
                var seeded by remember { mutableStateOf(false) }
                var reload by remember { mutableIntStateOf(0) }
                val current by remember(container) {
                    container.player.state.map { it.current }.distinctUntilChanged()
                }.collectAsState(initial = null)
                val song = current?.takeIf { isCatalogueTrack(it.id) }
                var include by remember(song?.id) { mutableStateOf(song != null) }
                val jam = room == MusicRoom.Jam
                LaunchedEffect(reload) {
                    try { rooms = api.shareRooms(room) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { rooms = emptyList(); error = "Couldn’t load your library." }
                }
                fun share(existing: ShareRoom?) {
                    if (busy) return
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val target = existing ?: created ?: api.createShareRoom(room, name).also { created = it }
                            if (existing == null && include && song != null && !seeded) {
                                if (jam) {
                                    val state = container.player.state.value
                                    check(state.current?.id == song.id) { "Track changed. Select the current song again." }
                                    // The server resets the playhead on a song change. Send the seek separately.
                                    api.jamControl(target.id, song.id, false)
                                    val now = container.player.state.value
                                    check(now.current?.id == song.id) { "Track changed. Try again." }
                                    api.jamControl(target.id, null, now.isPlaying, now.positionMs / 1000.0)
                                } else api.addBlendSong(target.id, song.id)
                                seeded = true
                            }
                            send(target.invite.message())
                            dismiss()
                            if (existing == null) open(room, target.id)
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                            error = if (created != null) "${room.name} created. Retry sharing below." else e.message ?: "Couldn’t share invite."
                        } finally { busy = false }
                    }
                }
                LazyColumn(Modifier.weight(1f, fill = false).padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text(if (jam) "Host a listening session" else "Create a shared playlist",
                            style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(),
                            enabled = !busy && created == null, singleLine = true, label = { Text("${room.name} name (optional)") })
                        if (song != null) Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(include, { include = it }, enabled = !busy && !seeded)
                            Text((if (jam) "Sync from here · " else "Add · ") + song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else if (current != null) {
                            Text("Only Groove catalogue tracks can be shared in a ${room.name}.", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Anyone with the invite code can join.", style = MaterialTheme.typography.bodySmall)
                        Button({ share(null) }, Modifier.fillMaxWidth(), enabled = !busy) {
                            Text(if (busy) "Sharing…" else if (created != null) "Retry invite" else "Create, invite & open")
                        }
                        error?.let {
                            Text(it, color = MaterialTheme.colorScheme.error)
                            if (created == null) TextButton({ error = null; reload++ }) { Text("Reload library") }
                        }
                    }
                    if (rooms == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    if (!rooms.isNullOrEmpty()) item { Text("Share an existing ${room.name}", style = MaterialTheme.typography.titleSmall) }
                    items(rooms.orEmpty(), key = { it.id }) { target ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(target.invite.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            TextButton({ share(target) }, enabled = !busy) { Text("Send invite") }
                        }
                    }
                }
            }
        }
    }
}

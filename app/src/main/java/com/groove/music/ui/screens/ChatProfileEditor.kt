package com.groove.music.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.groove.music.data.*
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.GrooveArtwork
import kotlinx.coroutines.*

@Composable
internal fun ChatProfileEditor(profile: ChatProfile?, user: User, onSaved: (ChatProfile) -> Unit, cancel: () -> Unit) {
    val api = LocalGrooveContainer.current.api
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable(user.id) { mutableStateOf(profile?.displayName ?: user.name.take(80)) }
    var handle by rememberSaveable(user.id) { mutableStateOf(profile?.username.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val validation = chatHandleError(handle)
    val changed = handle != profile?.username
    var available by remember(handle) { mutableStateOf<Boolean?>(null) }
    var checking by remember(handle) { mutableStateOf(false) }
    LaunchedEffect(handle) {
        if (validation == null && changed) {
            checking = true
            delay(350)
            available = try { api.chatAvailability(handle) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            checking = false
        }
    }
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (profile == null) "Create your chat profile" else "Edit chat profile",
            style = MaterialTheme.typography.titleLarge)
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val image = user.image
                if (!image.isNullOrBlank()) GrooveArtwork(image, Modifier.size(52.dp), shape = CircleShape, contentDescription = null)
                else Surface(Modifier.size(52.dp), CircleShape, color = MaterialTheme.colorScheme.primary) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(name.trim().take(1).uppercase().ifBlank { "@" }, style = MaterialTheme.typography.titleLarge)
                    }
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(name.trim().ifBlank { "Display name" }, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    Text("@" + handle.ifBlank { "username" }, style = MaterialTheme.typography.bodyMedium)
                }
                if (profile != null && !changed) IconButton(onClick = {
                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, "Find me on Groove • @" + profile.username)
                    }
                    context.startActivity(android.content.Intent.createChooser(share, "Share username"))
                }) { Icon(Icons.Rounded.Share, "Share username") }
            }
        }
        Text("Anyone can find your chat profile by name or @username and send you a message.",
            style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(name, { name = it.take(80); error = null }, Modifier.fillMaxWidth(),
            enabled = !saving, singleLine = true, label = { Text("Display name") })
        OutlinedTextField(handle, { handle = it.trim().trimStart('@').lowercase().take(33); error = null },
            Modifier.fillMaxWidth(), enabled = !saving, singleLine = true,
            prefix = { Text("@") }, label = { Text("Username") },
            isError = (handle.isNotEmpty() && validation != null) || available == false,
            supportingText = { Text(when {
                validation != null -> validation
                !changed -> "Your current username"
                checking -> "Checking availability…"
                available == false -> "Already taken. Try another username."
                available == true -> "Available"
                else -> "Availability will be checked when you save."
            }) })
        if (changed && profile != null) Text("Your old username will become available to others. Your chats will stay intact.",
            style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(enabled = !saving && !checking && validation == null && available != false && name.isNotBlank() &&
            (changed || name.trim() != profile?.displayName), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            onClick = {
                saving = true
                scope.launch {
                    try { onSaved(api.createChatProfile(handle, name.trim())) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { error = e.message ?: "Couldn’t save profile" }
                    finally { saving = false }
                }
            }) { Text(if (saving) "Saving…" else if (profile == null) "Create profile" else "Save changes") }
        if (profile != null) TextButton(onClick = cancel, enabled = !saving, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
    }
}

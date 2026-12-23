package com.groove.music.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.groove.music.data.*
import com.groove.music.ui.LocalGrooveContainer
import kotlinx.coroutines.*

@Composable
internal fun MessageActionDialog(
    mode: String,
    chosen: List<ChatMessage>,
    owner: String,
    thread: String,
    onDismiss: () -> Unit,
    onSubmit: suspend (MessageAction) -> Unit,
) {
    val container = LocalGrooveContainer.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf(chosen.singleOrNull()?.content.orEmpty()) }
    var targets by remember { mutableStateOf<List<ChatConversation>?>(null) }
    var target by remember { mutableStateOf<String?>(null) }
    val ids = remember { chosen.map { it.id } }
    val valid = chosen.isNotEmpty() && chosen.map { it.id } == ids

    LaunchedEffect(mode) {
        if (mode == "forward") {
            try {
                targets = withContext(Dispatchers.IO) {
                    container.api.chatConversations().filter { chat ->
                        chat.id != thread && chat.lastMessage?.content?.startsWith(PRIVATE_PREFIX) != true &&
                            container.session.privateCode("$owner/${chat.id}") == null
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = "Couldn’t load chats" }
        }
    }

    fun submit(action: String) {
        if (!valid || busy) return
        busy = true
        error = null
        scope.launch {
            try {
                onSubmit(MessageAction(action, ids, target, if (action == "edit") draft.trim() else null))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Try again" }
            finally { busy = false }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(when (mode) {
            "forward" -> "Forward to…"
            "edit" -> "Edit message"
            else -> if (ids.size == 1) "Delete message?" else "Delete ${ids.size} messages?"
        }) },
        text = {
            Column {
                when (mode) {
                    "edit" -> OutlinedTextField(draft, { if (it.length <= 4000) draft = it },
                        modifier = Modifier.fillMaxWidth(), maxLines = 6, enabled = !busy)
                    "forward" -> when {
                        targets == null && error == null -> CircularProgressIndicator()
                        targets?.isEmpty() == true -> Text("No other regular chats available")
                        else -> LazyColumn(Modifier.heightIn(max = 300.dp)) {
                            items(targets.orEmpty(), key = { it.id }) { chat ->
                                Surface(onClick = { target = chat.id }, enabled = !busy,
                                    shape = MaterialTheme.shapes.large,
                                    color = if (chat.id == target) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                        Text(chat.user.name)
                                        chat.user.username?.let { Text("@$it", style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                        }
                    }
                    else -> Text("Delete for me removes the selection from your account on all devices.")
                }
                if (!valid) Text("The selection has changed. Select the messages again.")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Column {
                if (mode == "delete" && chosen.all { it.userId == owner }) {
                    TextButton(enabled = valid && !busy, onClick = { submit("delete") }) {
                        Text("Delete for everyone", color = MaterialTheme.colorScheme.error)
                    }
                }
                val enabled = when (mode) {
                    "edit" -> draft.isNotBlank() && !draft.trim().startsWith(PRIVATE_PREFIX)
                    "forward" -> target != null
                    else -> true
                }
                Button(enabled = enabled && valid && !busy, onClick = { submit(if (mode == "delete") "hide" else mode) }) {
                    Text(when (mode) { "edit" -> "Save"; "forward" -> "Forward"; else -> "Delete for me" })
                }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } },
    )
}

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageMarks(
    owner: String,
    thread: String? = null,
    open: ((String) -> Unit)? = null,
    removed: (String) -> Unit = {},
    dismiss: () -> Unit,
) {
    val container = LocalGrooveContainer.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var busy by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var viewer by remember { mutableStateOf<ChatAttachment?>(null) }
    suspend fun load() {
        if (busy) return
        busy = true
        error = null
        try {
            val batch = withContext(Dispatchers.IO) {
                val keys = mutableMapOf<String, PrivateChat?>()
                container.api.messageMarks(thread, rows.size).map { message ->
                    if (!message.content.startsWith(PRIVATE_PREFIX)) message
                    else message.displayWith(keys.getOrPut(message.conversationId) {
                        runCatching { container.session.privateCode("$owner/${message.conversationId}")?.let(::PrivateChat) }.getOrNull()
                    })
                }
            }
            rows = (rows + batch).distinctBy { it.id }
            more = batch.size == 50
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = "Couldn’t load messages" }
        finally { busy = false }
    }
    LaunchedEffect(thread) { load() }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(if (thread == null) "Saved messages" else "Pinned messages",
            Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineSmall)
        Text(if (thread == null) "Only you can see these bookmarks. Deleted originals disappear here too."
            else "Pins are visible to both people.", Modifier.padding(20.dp, 8.dp), style = MaterialTheme.typography.bodySmall)
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows, key = { it.id }) { message ->
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(message.userName, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        if (message.content.isNotBlank()) Text(message.content)
                        message.attachment?.let { file ->
                            TextButton(onClick = { viewer = file }) { Text(file.name, maxLines = 2) }
                        }
                        Row {
                            if (open != null) TextButton(onClick = { dismiss(); open(message.conversationId) }) { Text("Open chat") }
                            TextButton(enabled = !busy, onClick = {
                                scope.launch {
                                    busy = true
                                    error = null
                                    try {
                                        container.api.applyMessageAction(message.conversationId,
                                            MessageAction(if (thread == null) "unsave" else "unpin", listOf(message.id)))
                                        rows = rows.filterNot { it.id == message.id }
                                        removed(message.id)
                                    } catch (e: CancellationException) { throw e }
                                    catch (e: Exception) { error = "Couldn’t update this message" }
                                    finally { busy = false }
                                }
                            }) { Text(if (thread == null) "Remove" else "Unpin") }
                        }
                    }
                }
            }
            item {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                when {
                    busy -> CircularProgressIndicator(Modifier.size(28.dp))
                    more -> TextButton(onClick = { scope.launch { load() } }) { Text(if (error == null) "Load more" else "Retry") }
                    rows.isEmpty() -> Text(if (thread == null) "Long-press a message to save it here." else "No pinned messages yet.")
                }
            }
        }
    }
    viewer?.let { file -> ChatViewer(rows.mapNotNull { it.attachment }, file) { viewer = null } }
}

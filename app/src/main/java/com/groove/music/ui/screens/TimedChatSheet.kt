package com.groove.music.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.groove.music.data.*
import com.groove.music.ui.LocalGrooveContainer
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

private val durations = mapOf(0 to "Keep", 60 to "1 min", 3600 to "1 hour", 86400 to "1 day", 604800 to "7 days")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimedChatSheet(
    thread: String, owner: String, draft: String, secret: PrivateChat?,
    canSend: Boolean, dismiss: () -> Unit, sent: (Boolean) -> Unit,
) {
    val api = LocalGrooveContainer.current.api
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var scheduled by remember { mutableStateOf<List<ChatMessage>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var at by remember { mutableStateOf<Long?>(null) }
    var lifetime by remember { mutableIntStateOf(0) }
    val formatter = remember { DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm").withZone(ZoneId.systemDefault()) }

    suspend fun reload() {
        try {
            scheduled = api.scheduledMessages(thread).map { it.displayWith(secret) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = "Couldn’t load scheduled messages" }
    }
    LaunchedEffect(thread) { reload() }
    LaunchedEffect(scheduled) {
        val next = scheduled?.firstNotNullOfOrNull { chatInstant(it.createdAt) } ?: return@LaunchedEffect
        delay((next.toEpochMilli() - System.currentTimeMillis() + 1500).coerceAtLeast(2000))
        reload()
    }
    fun runAction(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Try again" }
            finally { busy = false }
        }
    }
    ModalBottomSheet(onDismissRequest = { if (!busy) dismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("Message timing", style = MaterialTheme.typography.headlineSmall)
                if (!canSend || draft.isBlank()) {
                    Text("Write a text message without a reply or attachment to set its timing.")
                } else {
                    Text(draft, maxLines = 3, style = MaterialTheme.typography.bodyMedium)
                    Row {
                        FilterChip(at == null, { at = null }, { Text("Now") })
                        Spacer(Modifier.width(8.dp))
                        FilterChip(at != null, {
                            val start = Instant.ofEpochMilli(at ?: System.currentTimeMillis()+600000)
                                .atZone(ZoneId.systemDefault())
                            DatePickerDialog(context, { _, year, month, day ->
                                TimePickerDialog(context, { _, hour, minute ->
                                    at = LocalDateTime.of(year, month+1, day, hour, minute)
                                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                                }, start.hour, start.minute, android.text.format.DateFormat.is24HourFormat(context)).show()
                            }, start.year, start.monthValue-1, start.dayOfMonth).show()
                        }, { Text(at?.let { formatter.format(Instant.ofEpochMilli(it)) } ?: "Pick date & time") })
                    }
                    Text("Disappear after sending", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(durations.keys.toList()) { seconds ->
                            FilterChip(lifetime == seconds, { lifetime = seconds }, { Text(durations.getValue(seconds)) })
                        }
                    }
                    if (lifetime > 0) Text("People can still copy or screenshot messages. Older apps show an update notice.",
                        style = MaterialTheme.typography.bodySmall)
                    Button(enabled = !busy && (at != null || lifetime > 0), modifier = Modifier.fillMaxWidth(), onClick = {
                        val date = at
                        val ttl = lifetime
                        runAction {
                            require(date == null || date > System.currentTimeMillis()+5000) { "Choose a future time" }
                            require(secret != null || !draft.trim().startsWith(PRIVATE_PREFIX)) { "Reserved message prefix" }
                            val wire = secret?.seal(thread, owner, null, draft.trim(), null) ?: draft.trim()
                            api.sendTimed(thread, TimedRequest(wire, date, ttl))
                            sent(date != null)
                        }
                    }) { Text(if (at == null) "Send disappearing message" else "Schedule message") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text("Scheduled", style = MaterialTheme.typography.titleMedium)
                if (scheduled?.isEmpty() == true) Text("No pending messages")
                if (scheduled == null && error == null) CircularProgressIndicator(Modifier.size(24.dp))
            }
            items(scheduled.orEmpty(), key = { it.id }) { message ->
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text((chatInstant(message.createdAt)?.let(formatter::format) ?: "Time unavailable") +
                            if (message.lifetime > 0) " · expires after ${durations[message.lifetime]}" else "",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(message.content, maxLines = 4)
                        TextButton(enabled = !busy, onClick = {
                            runAction {
                                api.cancelScheduled(thread, message.id)
                                scheduled = scheduled?.filterNot { it.id == message.id }
                            }
                        }) { Text("Cancel send") }
                    }
                }
            }
        }
    }
}

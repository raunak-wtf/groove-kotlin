package com.groove.music.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.groove.music.data.*
import com.groove.music.ui.LocalGrooveContainer
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun PrivateSetup(existing: String?, restoring: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var code by remember { mutableStateOf(existing.orEmpty()) }
    val valid = remember(code) { runCatching { chatKey(code) }.isSuccess }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        icon = { Icon(Icons.Rounded.Lock, null) },
        title = { Text("Private chat") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Both people need this version of Groove. One person creates a key. Share it in person or through a separate secure channel. Never send it in this chat.")
                if (existing == null) {
                    OutlinedTextField(code, { code = it.trim().take(64) }, label = { Text("Shared key") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password))
                    if (code.isEmpty() && !restoring) OutlinedButton(onClick = { code = newChatKey() }) { Text("Generate key") }
                } else SelectionContainer { Text(existing) }
                Text("Only new messages sent with the lock are encrypted. Both people must activate the same key. Keep a secure copy for reinstall. Anyone with the key can read this chat. Names, timing and reactions remain visible to Groove.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            if (existing == null) Button(enabled = valid, onClick = { onSave(code) }) { Text("Use key") }
            else TextButton(onClick = onDismiss) { Text("Done") }
        },
        dismissButton = { if (existing == null) TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private class Recording(recorder: MediaRecorder, file: File) {
    private val recorder = recorder
    private val file = file
    val started = SystemClock.elapsedRealtime()
    private var closed = false
    fun finish(keep: Boolean): File? {
        if (closed) return null
        closed = true
        val ok = runCatching { recorder.stop() }.isSuccess
        recorder.release()
        if (keep && ok && file.length() > 0) return file
        file.delete()
        return null
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun VoiceComposer(enabled: Boolean, onFile: (File) -> Unit, onError: (String) -> Unit,
                           content: @Composable RowScope.() -> Unit) {
    val context = LocalContext.current
    val player = LocalGrooveContainer.current.player
    var take by remember { mutableStateOf<Recording?>(null) }
    var resumed by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose {
            resumed = false
            take?.finish(false)
            take = null
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) granted = true else onError("Allow microphone access to record a voice note")
    }
    LaunchedEffect(granted, resumed) {
        if (!granted || !resumed) return@LaunchedEffect
        granted = false
        if (!enabled || take != null) return@LaunchedEffect
        try {
            if (player.state.value.isPlaying) player.togglePlayPause()
            val file = File.createTempFile("voice-", ".m4a", context.cacheDir)
            val recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            try {
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioEncodingBitRate(64000)
                recorder.setAudioSamplingRate(44100)
                recorder.setOutputFile(file)
                recorder.prepare()
                recorder.start()
                take = Recording(recorder, file)
            } catch (e: Exception) { recorder.release(); file.delete(); throw e }
        } catch (_: Exception) { onError("Microphone unavailable. Try again.") }
    }
    val active = take
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (active == null) {
            content()
        } else {
            var seconds by remember(active) { mutableIntStateOf(0) }
            fun stop() {
                take = null
                active.finish(true)?.let(onFile) ?: onError("Recording too short. Try again.")
            }
            LaunchedEffect(active) {
                while (seconds < 300) {
                    delay(250)
                    seconds = ((SystemClock.elapsedRealtime() - active.started) / 1000).toInt()
                }
                stop()
            }
            IconButton(onClick = { active.finish(false); take = null }) { Icon(Icons.Rounded.Delete, "Discard recording") }
            Text("●  Recording  %d:%02d".format(seconds / 60, seconds % 60), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
            FilledTonalButton(onClick = { stop() }) { Text("Attach") }
        }
        if (enabled && active == null) IconButton(onClick = {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                granted = true else permission.launch(Manifest.permission.RECORD_AUDIO)
        }) { Icon(Icons.Rounded.Mic, "Record voice note") }
    }
}

internal suspend fun uploadChatFile(api: GrooveApi, file: File, mime: String, privateMode: Boolean): ChatAttachment =
    withContext(Dispatchers.IO) {
        try {
            val name = file.name.replace(Regex("^chat-upload-[0-9]+-"), "")
            if (!privateMode) return@withContext api.uploadChatAttachment(file, mime).copy(name = name)
            val key = newChatKey()
            val encrypted = File.createTempFile("private-", ".gchat", file.parentFile)
            try {
                val stream = privateStream(key)
                require(stream.expectedCiphertextSize(file.length()) <= 50L * 1024 * 1024) { "File too large for encrypted upload" }
                encrypted.outputStream().use { out ->
                    stream.newEncryptingStream(out, "GrooveFile1".toByteArray()).use { secured ->
                        file.inputStream().use { it.copyTo(secured, 65536) }
                    }
                }
                api.uploadChatAttachment(encrypted, "application/octet-stream").copy(
                    name = name, mime = mime, size = file.length(), privateKey = key)
            } finally { encrypted.delete() }
        } finally { file.delete() }
    }

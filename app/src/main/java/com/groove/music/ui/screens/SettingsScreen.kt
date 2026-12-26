package com.groove.music.ui.screens

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.LaunchedEffect
import com.groove.music.data.chooseGoogleAccount
import kotlinx.coroutines.CancellationException
import com.groove.music.data.YouTubeQuality
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.groove.music.BuildConfig
import com.groove.music.data.SettingsStore
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.GrooveArtwork
import com.groove.music.ui.components.GrooveChip
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val container = LocalGrooveContainer.current
    val mode by container.connectivity.mode.collectAsState()
    val player = container.player
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by container.session.session.collectAsState()
    val theme by container.settings.theme.collectAsState()
    val dynamicColor by container.settings.dynamicColor.collectAsState()
    val dataSaver by container.settings.dataSaver.collectAsState()
    val wifiOnly by container.settings.wifiOnlyDownloads.collectAsState()
    val autoplay by container.settings.autoplay.collectAsState()
    val quality by container.settings.youtubeQuality.collectAsState()
    val speed by container.settings.playbackSpeed.collectAsState()
    val skipSilence by container.settings.skipSilence.collectAsState()
    val stopOnTaskClear by container.settings.stopMusicOnTaskClear.collectAsState()
    val baseUrl by container.settings.baseUrl.collectAsState()
    val downloads by container.downloads.downloads.collectAsState()
    val status by remember(player) {
        player.state.map { it.connected to it.queue.size }.distinctUntilChanged()
    }.collectAsState(initial = false to 0)
    var serverUrl by remember(baseUrl) { mutableStateOf(baseUrl) }
    val toast = { message: String -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }

    var editing by remember(session?.user?.id, baseUrl, mode.offline) { mutableStateOf(false) }
    var profile by remember(session?.user?.id, baseUrl) { mutableStateOf<com.groove.music.data.ChatProfile?>(null) }
    var fetching by remember { mutableStateOf(false) }
    if (editing) session?.user?.let { user ->
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { editing = false },
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            ChatProfileEditor(profile, user, settings = true, cancel = { editing = false }, onSaved = {
                profile = it
                editing = false
                toast("Profile updated")
            })
        }
    }
    val activity = LocalActivity.current
    var clientId by remember(baseUrl, session?.user?.id) { mutableStateOf<String?>(null) }
    var linked by remember(session?.user?.id) { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    LaunchedEffect(baseUrl, session?.user?.id, mode.offline) {
        if (!mode.offline && session != null && baseUrl == BuildConfig.GROOVE_BASE_URL.trimEnd('/')) {
            try {
                val id = container.api.signInOptions().googleServerClientId
                if (id != null) linked = container.api.googleLinked()
                clientId = id
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { clientId = null }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                "Settings",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        item { LegalLinks() }
        if (!mode.offline) item {
            SettingsCard(title = "Music taste") {
                var genres by remember(session?.user?.id) { mutableStateOf<String?>(null) }
                var busy by remember { mutableStateOf(false) }
                Text("Choose up to five favourite genres to guide discovery, especially during your first five plays.")
                if (genres != null) OutlinedTextField(genres.orEmpty(), { genres = it.take(220) },
                    label = { Text("Genres, separated by commas") }, placeholder = { Text("Pop, Indie, Hip Hop") },
                    modifier = Modifier.fillMaxWidth(), enabled = !busy)
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val input = genres?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }
                            val saved = container.api.preferredGenres(input)
                            genres = if (input == null) saved.joinToString(", ") else null
                            if (input != null) toast("Music taste saved")
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { toast(e.message ?: "Couldn’t load music taste") }
                        finally { busy = false }
                    }
                }) { Text(if (busy) "Please wait…" else if (genres == null) "Choose genres" else "Save genres") }
            }
        }
        item {
            SettingsCard(title = "Connection") {
                SwitchRow("Offline only", if (mode.manual) "Only play downloaded music" else
                    if (mode.offline) "Offline until internet returns" else "Switch automatically when internet drops",
                    mode.manual, container.connectivity::manual)
            }
        }
        if (!mode.offline) item {
            SettingsCard(title = "Account") {
                val user = session?.user
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GrooveArtwork(
                        fileId = user?.image,
                        modifier = Modifier.size(56.dp),
                        shape = CircleShape,
                        contentDescription = user?.name,
                    )
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(user?.name ?: "Listener", style = MaterialTheme.typography.titleMedium)
                        Text(
                            user?.email ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(enabled = user != null && !fetching, onClick = {
                    fetching = true
                    scope.launch {
                        try {
                            profile = container.api.chatProfile()
                            editing = true
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { toast(e.message ?: "Couldn’t load profile") }
                        finally { fetching = false }
                    }
                }) { Text(if (fetching) "Loading…" else "Edit profile") }
                val googleId = clientId
                if (googleId != null && activity != null) {
                    if (linked) Text("Google connected", style = MaterialTheme.typography.labelLarge)
                    else TextButton(enabled = !linking, onClick = {
                        linking = true
                        scope.launch {
                            try {
                                if (container.api.chooseGoogleAccount(activity, googleId, link = true)) {
                                    linked = true
                                    toast("Google connected")
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { toast("Couldn’t connect Google. Choose the same email as your Groove account.") }
                            finally { linking = false }
                        }
                    }) { Text(if (linking) "Connecting…" else "Connect Google") }
                }
                Spacer(Modifier.height(12.dp))
                Surface(
                    onClick = {
                        scope.launch {
                            com.groove.music.data.clearGoogleSession(context)
                            container.api.signOut()
                            player.clear()
                        }
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Logout,
                            null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            "Sign out",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        if (!mode.offline) item {
            SettingsCard(title = "Server") {
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Groove server URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            container.settings.setBaseUrl(serverUrl)
                            serverUrl = SettingsStore.normalizeUrl(serverUrl)
                            toast("Server URL saved")
                        },
                        shape = CircleShape,
                    ) { Text("Save") }
                    TextButton(onClick = { serverUrl = baseUrl }) { Text("Reset") }
                }
                Text(
                    "Streaming, artwork and offline downloads use this server.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SettingsCard(title = "Appearance") {
                Text("Theme", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("dark", "light", "system")) { mode ->
                        GrooveChip(
                            selected = theme == mode,
                            onClick = { container.settings.setTheme(mode) },
                            label = { Text(mode.replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                SwitchRow(
                    title = "Artwork colours",
                    subtitle = "Tint the spotlight and player with cover art",
                    checked = dynamicColor,
                    onChange = { container.settings.setDynamicColor(it) },
                )
            }
        }
        item {
            SettingsCard(title = "Playback") {
                Text("Streaming & download quality", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    YouTubeQuality.entries.forEach { tier ->
                        GrooveChip(
                            selected = quality == tier,
                            onClick = { container.settings.setYouTubeQuality(tier) },
                            label = { Text(if (tier == YouTubeQuality.HIGH) "High" else "Normal") },
                        )
                    }
                }
                Text(
                    (if (quality == YouTubeQuality.HIGH) "Best available audio. Uses more data." else "Standard audio when available.") +
                        " Applies to new YouTube streams and downloads. Groove files play in their original quality.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Playback speed · ${String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales[0], "%.2f", speed)}×",
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0.75f, 1f, 1.25f, 1.5f, 2f)) { value ->
                        GrooveChip(
                            selected = kotlin.math.abs(speed - value) < 0.001f,
                            onClick = { player.setSpeed(value) },
                            label = { Text("${value}×") },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                SwitchRow(
                    title = "Skip silence",
                    subtitle = "Skip long silent gaps while playing",
                    checked = skipSilence,
                    onChange = { player.setSkipSilence(it) },
                )
                SwitchRow(
                    title = "Autoplay radio",
                    subtitle = "Keep the music going when the queue ends",
                    checked = autoplay,
                    onChange = { container.settings.setAutoplay(it) },
                )
                SwitchRow(
                    title = "Data saver",
                    subtitle = "Pause speculative preloading",
                    checked = dataSaver,
                    onChange = { container.settings.setDataSaver(it) },
                )
                val manager = remember(context) { context.getSystemService(android.app.NotificationManager::class.java) }
                var warning by remember { mutableStateOf<String?>(null) }
                androidx.lifecycle.compose.LifecycleResumeEffect(manager) {
                    warning = when {
                        manager.getNotificationChannel("groove_playback")?.importance ==
                            android.app.NotificationManager.IMPORTANCE_NONE -> "Groove playback notifications are turned off in Android."
                        !manager.areNotificationsEnabled() -> "Android notifications are turned off for Groove."
                        else -> null
                    }
                    onPauseOrDispose { }
                }
                warning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = {
                    val intent = if (manager.getNotificationChannel("groove_playback") != null &&
                        manager.areNotificationsEnabled()) {
                        android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, "groove_playback")
                    } else android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    intent.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                    runCatching { context.startActivity(intent) }.onFailure { toast("Open Groove notifications in Android settings") }
                }) { Text("Playback notification settings") }
                SwitchRow(
                    title = "Stop music when app is closed",
                    subtitle = "When off, playback and notification controls survive removing Groove from recents",
                    checked = stopOnTaskClear,
                    onChange = { container.settings.setStopMusicOnTaskClear(it) },
                )
            }
        }
        item {
            SettingsCard(title = "Offline downloads") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.DownloadDone,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${downloads.size} songs downloaded",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            "${formatBytes(downloads.values.sumOf { it.sizeBytes })} stored on this device",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                SwitchRow(
                    title = "Download on Wi-Fi only",
                    subtitle = "Wait for an unmetered connection",
                    checked = wifiOnly,
                    onChange = { container.settings.setWifiOnlyDownloads(it) },
                )
                if (downloads.isNotEmpty()) {
                    TextButton(onClick = {
                        container.downloads.clearAll()
                        toast("Offline downloads cleared")
                    }) { Text("Clear all downloads") }
                }
            }
        }
        item {
            SettingsCard(title = "About") {
                Text("Groove for Android", style = MaterialTheme.typography.titleMedium)
                val ui by container.update.ui.state.collectAsState()
                SwitchRow(
                    title = "Live interface updates",
                    subtitle = when {
                        !ui.enabled -> "Using the built-in layout"
                        ui.revision == 0 -> "Ready for signed layout updates"
                        else -> "Interface revision ${ui.revision} · applied automatically"
                    },
                    checked = ui.enabled,
                    onChange = {
                        container.update.ui.enable(it)
                        if (it) container.update.refresh()
                    },
                )
                var checking by remember { mutableStateOf(false) }
                TextButton(enabled = !checking, onClick = {
                    checking = true
                    scope.launch {
                        try { toast(container.update.check(manual = true)) }
                        finally { checking = false }
                    }
                }) { Text(if (checking) "Checking…" else "Check for updates") }
                var report by remember { mutableStateOf<String?>(null) }
                TextButton(onClick = {
                    report = "Checking…"
                    scope.launch { report = com.groove.music.data.restartReport(context.applicationContext) }
                }, enabled = report != "Checking…") { Text("Check last restart") }
                report?.let { details ->
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(details, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(
                    "Version ${BuildConfig.VERSION_NAME} · Material 3 Expressive",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Player: ${if (status.first) "ready" else "connecting"} · Queue: ${status.second} songs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@androidx.compose.runtime.Composable
internal fun LegalLinks() {
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    androidx.compose.foundation.layout.Row {
        listOf("Terms", "Privacy", "Disclaimer").forEach { name ->
            androidx.compose.material3.TextButton(onClick = {
                links.openUri(BuildConfig.GROOVE_BASE_URL.trimEnd('/') + "/" + name.lowercase())
            }) { Text(name) }
        }
    }
}

package com.groove.music.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.groove.music.data.UpdateState
import com.groove.music.ui.LocalGrooveContainer

/** Update ribbon pinned above every screen whenever a newer Groove is served. */
@Composable
fun UpdateBanner() {
    val update = LocalGrooveContainer.current.update
    val state by update.states.collectAsState()
    var allowed by remember { mutableStateOf(update.canInstall()) }
    val offline = com.groove.music.ui.LocalOffline.current
    LifecycleResumeEffect(offline) {
        allowed = update.canInstall()
        if (!offline) update.refresh()
        onPauseOrDispose { }
    }
    AnimatedVisibility(visible = state != UpdateState.Hidden) {
        val colors = MaterialTheme.colorScheme
        val failed = state is UpdateState.Failed
        Surface(
            color = if (failed) colors.errorContainer else colors.primaryContainer,
            contentColor = if (failed) colors.onErrorContainer else colors.onPrimaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.statusBarsPadding()) {
                when (val current = state) {
                    is UpdateState.Available -> BannerRow {
                        Text("Groove ${current.info.versionName} is ready to install",
                            Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        BannerAction("Update") { update.download(current.info) }
                        BannerClose { update.dismiss(current.info) }
                    }
                    is UpdateState.Downloading -> Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        val fraction = if (current.total > 0) current.read.toFloat() / current.total else 0f
                        Text(if (current.total > 0) "Downloading update · ${(fraction * 100).toInt()}%"
                                else "Downloading update…",
                            style = MaterialTheme.typography.labelMedium)
                        LinearProgressIndicator(progress = { fraction },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp), color = colors.primary,
                            trackColor = colors.primary.copy(alpha = 0.2f))
                    }
                    is UpdateState.Ready -> BannerRow {
                        Text("Groove ${current.info.versionName} downloaded",
                            Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        BannerAction(if (allowed) "Install" else "Allow installs") {
                            if (allowed) update.install(current.file) else update.openInstallSettings()
                        }
                    }
                    is UpdateState.Failed -> BannerRow {
                        Text(current.message, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        BannerAction("Retry") { update.download(current.info) }
                        BannerClose { update.dismiss(current.info) }
                    }
                    UpdateState.Hidden -> {}
                }
            }
        }
    }
}

@Composable
private fun BannerRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
        .heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun BannerAction(label: String, action: () -> Unit) {
    Button(onClick = action, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun BannerClose(action: () -> Unit) {
    IconButton(onClick = action, Modifier.size(48.dp)) {
        Icon(Icons.Rounded.Close, "Dismiss update notice", modifier = Modifier.size(18.dp))
    }
}

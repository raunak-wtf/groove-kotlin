package com.groove.music.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.groove.music.data.Song
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.theme.GrooveCream
import com.groove.music.ui.theme.GrooveLilac
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Keep a short lavender wave ahead of the thumb at startup. Only elapsed time is yellow. */
@Composable
internal fun PlaybackWave(progress: Float, moving: Boolean) {
    val phase = if (moving) rememberInfiniteTransition(label = "Playback").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)), label = "Wave",
    ) else null
    val path = remember { Path() }
    Canvas(Modifier.fillMaxWidth().height(18.dp)) {
        val y = size.height / 2
        val wave = 22.dp.toPx()
        val x = progress.coerceIn(0f, 1f) * size.width
        val end = maxOf(x, if (moving) wave * 1.5f else 0f).coerceAtMost(size.width)
        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        val track = GrooveLilac.copy(alpha = .6f)
        if (end < size.width) drawLine(track, Offset(end, y), Offset(size.width, y), stroke.width)
        path.reset()
        var left = -(phase?.value ?: 0f) * wave
        path.moveTo(left, y)
        while (left < end) {
            path.quadraticTo(left + wave / 4, y - 7.dp.toPx(), left + wave / 2, y)
            path.quadraticTo(left + 3 * wave / 4, y + 7.dp.toPx(), left + wave, y)
            left += wave
        }
        if (end > x) clipRect(left = x, right = end) { drawPath(path, track, style = stroke) }
        if (x > 0) clipRect(right = x) { drawPath(path, GrooveCream, style = stroke) }
    }
}

@Composable
internal fun downloadProgress(id: String): Int? {
    val store = LocalGrooveContainer.current.downloads
    val value by remember(store, id) {
        store.progress.map { it[id] }.distinctUntilChanged()
    }.collectAsState(initial = null)
    return value
}

@Composable
fun SongArtwork(
    song: Song,
    modifier: Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    contentDescription: String? = song.title,
) {
    val percent = downloadProgress(song.id)
    if (percent == null) {
        GrooveArtwork(song.coverFileId, modifier, shape, contentDescription)
        return
    }
    Box(modifier) {
        GrooveArtwork(song.coverFileId, Modifier.matchParentSize().padding(5.dp), CircleShape, contentDescription)
        val ring = Modifier.matchParentSize().semantics {
            this.contentDescription = if (percent <= 0) "Preparing download" else "Downloading $percent%"
        }
        val track = MaterialTheme.colorScheme.onSurface.copy(alpha = .22f)
        if (percent <= 0) CircularProgressIndicator(modifier = ring, trackColor = track, strokeWidth = 3.dp)
        else CircularProgressIndicator(progress = { percent / 100f }, modifier = ring, trackColor = track, strokeWidth = 3.dp)
    }
}

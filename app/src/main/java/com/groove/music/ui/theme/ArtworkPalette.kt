package com.groove.music.ui.theme

import android.content.Context
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.BitmapImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import com.groove.music.data.PlaybackPriority
import com.groove.music.data.Song
import com.groove.music.ui.LocalGrooveContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Extracts a readable accent colour from artwork, cached by URL. */
object ArtworkPalette {
    private val cache = LruCache<String, Int>(48)

    private val locks = Array(8) { Mutex() }

    suspend fun load(url: String, context: Context): Int? = withContext(Dispatchers.Default) {
        cache.get(url)?.let { return@withContext it }
        // Give the visible cover a head start. The player, mini player and Home
        // share Coil's cache and only one small software bitmap per palette.
        delay(250)
        PlaybackPriority.yieldForAudio(3000)
        locks[url.hashCode() and 7].withLock {
            cache.get(url) ?: extract(url, context)?.also { cache.put(url, it) }
        }
    }

    private suspend fun extract(url: String, context: Context): Int? {
        return try {
            val request = ImageRequest.Builder(context).data(url)
                .size(128, 128).scale(Scale.FIT).allowHardware(false).build()
            val result = context.imageLoader.execute(request) as? SuccessResult ?: return null
            val bitmap = (result.image as? BitmapImage)?.bitmap ?: return null
            val palette = Palette.from(bitmap).generate()
            val swatch = palette.vibrantSwatch
                ?: palette.lightVibrantSwatch
                ?: palette.mutedSwatch
                ?: palette.dominantSwatch
            val rgb = swatch?.rgb ?: return null
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(rgb, hsl)
            hsl[1] = hsl[1].coerceIn(0.48f, 0.9f)
            hsl[2] = hsl[2].coerceIn(0.56f, 0.72f)
            ColorUtils.HSLToColor(hsl)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}

@Composable
fun rememberArtworkAccent(song: Song?, enabled: Boolean = true): Color? {
    val container = LocalGrooveContainer.current
    val url = if (!com.groove.music.ui.LocalOffline.current && enabled && song?.youtubeId == null) container.api.mediaUrl(song?.coverFileId) else null
    val context = LocalContext.current.applicationContext
    val color by produceState<Color?>(initialValue = null, url) {
        value = null
        value = url?.let { ArtworkPalette.load(it, context)?.let { rgb -> Color(rgb) } }
    }
    return color
}

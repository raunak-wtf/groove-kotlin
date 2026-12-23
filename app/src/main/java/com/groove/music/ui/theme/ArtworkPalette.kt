package com.groove.music.ui.theme

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.groove.music.GrooveApp
import com.groove.music.data.Song
import com.groove.music.ui.LocalGrooveContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Extracts a readable accent colour from artwork, cached by URL. */
object ArtworkPalette {
    private val cache = LruCache<String, Int>(48)

    suspend fun load(url: String, client: okhttp3.OkHttpClient): Int? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { return@withContext it }
        runCatching {
            val request = Request.Builder().url(url).build()
            val bytes = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                response.body.bytes()
            }
            val options = BitmapFactory.Options().apply { inSampleSize = 2 }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?: return@withContext null
            val palette = Palette.from(bitmap).generate()
            bitmap.recycle()
            val swatch = palette.vibrantSwatch
                ?: palette.lightVibrantSwatch
                ?: palette.mutedSwatch
                ?: palette.dominantSwatch
            val rgb = swatch?.rgb ?: return@withContext null
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(rgb, hsl)
            hsl[1] = hsl[1].coerceIn(0.48f, 0.9f)
            hsl[2] = hsl[2].coerceIn(0.56f, 0.72f)
            val adjusted = ColorUtils.HSLToColor(hsl)
            cache.put(url, adjusted)
            adjusted
        }.getOrNull()
    }
}

@Composable
fun rememberArtworkAccent(song: Song?, enabled: Boolean = true): Color? {
    val container = LocalGrooveContainer.current
    val url = if (!com.groove.music.ui.LocalOffline.current && enabled && song?.youtubeId == null) container.api.mediaUrl(song?.coverFileId) else null
    val color by produceState<Color?>(initialValue = null, url) {
        value = url?.let { ArtworkPalette.load(it, container.okHttpClient)?.let { rgb -> Color(rgb) } }
    }
    return color
}

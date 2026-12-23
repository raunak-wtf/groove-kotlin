package com.groove.music.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.util.LruCache
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

@UnstableApi
internal class GrooveBitmapLoader(
    private val client: OkHttpClient,
    private val scope: CoroutineScope,
) : BitmapLoader {
    private val cache = LruCache<String, Bitmap>(24)
    private val placeholder by lazy {
        Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.parseColor("#302875"))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F8E6BC")
                textSize = 150f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("♪", 128f, 182f, paint)
        }
    }

    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size)
        return if (bitmap != null) Futures.immediateFuture(bitmap)
        else Futures.immediateFuture(placeholder)
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        val url = uri.toString()
        cache.get(url)?.let {
            future.set(it)
            return future
        }
        scope.launch(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(url).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IllegalStateException("Artwork unavailable (${response.code})")
                    val bytes = response.body.bytes()
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: throw IllegalStateException("Invalid artwork")
                    cache.put(url, bitmap)
                    future.set(bitmap)
                }
            } catch (_: Throwable) {
                future.set(placeholder)
            }
        }
        return future
    }
}

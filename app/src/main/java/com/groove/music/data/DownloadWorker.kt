package com.groove.music.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.groove.music.GrooveApp
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private companion object {
        val slot = kotlinx.coroutines.sync.Semaphore(1)
    }

    override suspend fun doWork(): Result {
        slot.acquire()
        return try { download() } finally { slot.release() }
    }

    private suspend fun download(): Result = withContext(Dispatchers.IO) {
        kotlinx.coroutines.withTimeoutOrNull(8000L) { while (PlaybackPriority.buffering) kotlinx.coroutines.delay(250) }
        val app = applicationContext as GrooveApp
        if (app.container.connectivity.offline) return@withContext Result.retry()
        val store = app.container.downloads
        val songId = inputData.getString("songId") ?: return@withContext Result.failure()
        if (store.suffix != inputData.getString("owner").orEmpty() || app.container.session.token() == null) return@withContext Result.retry()
        val song = store.queued.value[songId] ?: return@withContext Result.failure()
        if (!store.active(song.id, id)) return@withContext Result.failure()
        val temp = File(store.dir, "$id.part")
        try {
            val quality = YouTubeQuality.entries.find { it.name == inputData.getString("quality") }
                ?: app.container.settings.youtubeQuality.value
            suspend fun save(input: java.io.InputStream, total: Long, track: Song, bitrate: Int? = null): Result {
                temp.parentFile?.mkdirs()
                var written = 0L
                var lastUpdate = 0L
                store.updateProgress(song.id, id, if (total > 0) 1 else -1)
                store.audio.write(temp, song.audioFileId) { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        ensureActive()
                        if (isStopped || !store.active(song.id, id)) throw CancellationException()
                        if (store !== app.container.downloads || app.container.connectivity.offline) throw IOException("Offline")
                        // Pace large transfers while music is active, with extra headroom on rebuffer.
                        val count = input.read(buffer, 0, if (PlaybackPriority.active) 8192 else buffer.size)
                        if (count > 0 && PlaybackPriority.active) {
                            val rate = if (PlaybackPriority.buffering) 32 else 256
                            kotlinx.coroutines.delay((count.toLong() * 1000 / (rate * 1024)).coerceAtLeast(1))
                        }
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        written += count
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (total > 0 && now - lastUpdate >= 80) {
                            store.updateProgress(song.id, id, (written * 100 / total).toInt().coerceAtLeast(1))
                            lastUpdate = now
                        }
                    }
                }
                if (written == 0L || (total >= 0 && total != written)) throw IOException("Incomplete download")
                ensureActive()
                val old = store.downloads.value[song.id]
                store.complete(track, id, temp, quality.name.takeIf { song.youtubeId != null }, bitrate)
                val replacement = store.downloads.value[song.id]
                if (old != null && replacement != null && old.filePath != replacement.filePath) {
                    withContext(Dispatchers.Main.immediate) {
                        if (app.container.downloads === store) app.container.activePlayer()?.onDownloadReplaced(song.id)
                    }
                }
                return Result.success()
            }
            val videoId = song.youtubeId
            if (videoId != null) {
                NativeMusic.shared.register(song)
                return@withContext NativeMusic.shared.open(videoId, quality = quality).use { source ->
                    save(source, source.length, source.format.metadata(song), source.format.bitrate.takeIf { it > 0 })
                }
            }
            val request = Request.Builder().url(app.container.api.audioUrl(song.audioFileId)).build()
            app.container.api.client.newCall(request).execute().use { response ->
                if (response.code !in listOf(200, 206)) {
                    if (response.code in 500..599 || response.code == 429) throw IOException("Server busy")
                    store.fail(song.id, id, "Download failed (${response.code})")
                    return@withContext Result.failure()
                }
                val body = response.body
                val mime = body.contentType()
                if (mime?.type == "text" || mime?.subtype == "json") throw IOException("Expected audio")
                val total = downloadLength(response.code, body.contentLength(), response.header("Content-Range"))
                save(body.byteStream(), total, song)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (store !== app.container.downloads || app.container.connectivity.offline) return@withContext Result.retry()
            if (e is IOException && e !is YouTubeUnavailable && runAttemptCount < 2 && store.active(song.id, id)) {
                store.updateProgress(song.id, id, 0)
                Result.retry()
            } else {
                store.fail(song.id, id, e.message ?: "Download failed")
                Result.failure()
            }
        } finally {
            temp.delete()
        }
    }
}

// Some CDN responses omit Content-Length. Only cache a complete representation.
internal fun downloadLength(status: Int, length: Long, range: String?): Long {
    if (status == 200 && range == null) return length
    val total = range?.substringAfterLast('/')?.toLongOrNull()
    if (status != 206 || total == null || total <= 0 || range != "bytes 0-${total - 1}/$total" ||
        (length >= 0 && length != total)
    ) throw IOException("Incomplete download")
    return total
}

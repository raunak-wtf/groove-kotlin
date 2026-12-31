package com.groove.music.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Only reconcile requests that were already present before the scheduler query. */
internal fun interruptedDownloads(
    restored: Map<String, *>,
    current: Map<String, *>,
    queuedSongs: Set<String>,
    activeJobs: Set<String>,
): List<String> = restored.keys.filter { songId ->
    val job = restored[songId]
    current.containsKey(songId) && current[songId] == job &&
        (songId !in queuedSongs || job !is String || job !in activeJobs)
}

/** Native-only offline downloads stored in app-private storage. */
class DownloadStore(
    private val context: Context,
    private val settings: SettingsStore,
    private val json: Json,
    internal val suffix: String,
) {
    internal val dir = File(context.filesDir, "offline$suffix")
    private val indexFile = File(dir, "index.json")

    private val _downloads = MutableStateFlow(loadIndex())
    val downloads: StateFlow<Map<String, DownloadedSong>> = _downloads

    internal val audio = OfflineAudio(File(context.noBackupFilesDir, "offline$suffix.keys"))
    private val jobs = context.getSharedPreferences("offline_jobs$suffix", Context.MODE_PRIVATE)
    // Keep large metadata out of WorkManager's size-limited input Data.
    private val pending = context.getSharedPreferences("offline_pending$suffix", Context.MODE_PRIVATE)
    private val _queued = MutableStateFlow(restoreQueue())

    private fun restoreQueue(): Map<String, Song> = jobs.all.keys.mapNotNull { id ->
        runCatching {
            val raw = pending.getString(id, null) ?: return@mapNotNull null
            val song = json.decodeFromString(Song.serializer(), raw)
            if (song.id == id) id to song else null
        }.getOrNull()
    }.toMap()
    val queued: StateFlow<Map<String, Song>> = _queued
    private val _progress = MutableStateFlow(_queued.value.keys.associateWith { 0 })
    val progress: StateFlow<Map<String, Int>> = _progress

    private val _errors = MutableStateFlow<Map<String, String>>(emptyMap())
    val errors: StateFlow<Map<String, String>> = _errors

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        // A process death can leave a preference entry without a WorkManager request.
        // Take the snapshot before callers can enqueue, then query this owner's jobs once.
        val restored = jobs.all
        if (restored.isNotEmpty()) scope.launch {
            val active = try {
                WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG + suffix).first()
                    .filterNot { it.state.isFinished }.mapTo(hashSetOf()) { it.id.toString() }
            } catch (_: Exception) {
                // A failed scheduler query is not evidence that a download was lost.
                return@launch
            }
            synchronized(this@DownloadStore) {
                val lost = interruptedDownloads(restored, jobs.all, _queued.value.keys, active)
                if (lost.isEmpty()) return@synchronized
                jobs.edit().apply { lost.forEach { remove(it) } }.apply()
                pending.edit().apply { lost.forEach { remove(it) } }.apply()
                _queued.update { it - lost }
                _progress.update { it - lost }
                _errors.update { it + lost.associateWith { "Download interrupted. Tap Download to retry." } }
            }
        }
        // Convert existing app-private downloads without re-fetching the songs.
        scope.launch {
            for (entry in downloads.value.values) {
                val source = File(entry.filePath)
                if (source.extension != "audio") continue
                val temp = File(dir, "${UUID.randomUUID()}.part")
                try {
                    audio.write(temp, entry.song.audioFileId) { out -> source.inputStream().use { it.copyTo(out, 65536) } }
                    synchronized(this@DownloadStore) {
                        if (downloads.value[entry.song.id] == entry) {
                            publish(entry.song, temp, entry.downloadedAt)
                            source.delete()
                        }
                    }
                } catch (_: Exception) {
                    // Keep the working private copy and retry migration on next launch.
                    _errors.update { it + (entry.song.id to "Couldn’t upgrade this download. Check storage space.") }
                } finally { temp.delete() }
            }
        }
    }

    private fun loadIndex(): Map<String, DownloadedSong> {
        return runCatching {
            if (!indexFile.exists()) return emptyMap()
            val list = json.decodeFromString(
                ListSerializer(DownloadedSong.serializer()),
                indexFile.readText(),
            )
            list.filter { File(it.filePath).let { f -> f.parentFile == dir && f.isFile && f.length() == it.sizeBytes && f.length() > 0 } }.associateBy { it.song.id }
        }.getOrDefault(emptyMap())
    }

    @Synchronized
    internal fun openAudio(songId: String, audioId: String): java.nio.channels.SeekableByteChannel? {
        val entry = _downloads.value[songId] ?: return null
        if (entry.song.audioFileId != audioId) return null
        val file = File(entry.filePath)
        if (!file.isFile || file.length() != entry.sizeBytes) return null
        return if (file.extension == "audio") file.inputStream().channel else audio.open(file, audioId)
    }

    // Keep the last source through prebuffering, even after the underlying stream closes.
    private val streamed = object : LinkedHashMap<String, Boolean>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 256
    }
    @Synchronized internal fun noteSource(id: String, local: Boolean) {
        if (local) streamed.remove(id) else streamed[id] = true
    }
    @Synchronized internal fun wasStreamed(id: String) = id in streamed

    fun isDownloaded(songId: String): Boolean = _downloads.value.containsKey(songId)

    fun totalBytes(): Long = _downloads.value.values.sumOf { it.sizeBytes }

    fun dismissErrors() {
        _errors.value = emptyMap()
    }

    @Synchronized
    fun download(song: Song, upgrade: Boolean = false) {
        if (song.id in _progress.value) return
        val quality = settings.youtubeQuality.value
        val old = _downloads.value[song.id]
        if (old != null && (!upgrade || song.youtubeId == null || quality != YouTubeQuality.HIGH ||
                old.requestedQuality == quality.name)) return
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (settings.wifiOnlyDownloads.value) NetworkType.UNMETERED else NetworkType.CONNECTED,
            )
            .build()
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf("songId" to song.id, "owner" to suffix, "quality" to quality.name))
            .addTag(TAG + suffix)
            .build()
        pending.edit().putString(song.id, json.encodeToString(Song.serializer(), song)).apply()
        jobs.edit().putString(song.id, request.id.toString()).apply()
        _queued.update { it + (song.id to song) }
        _errors.update { it - song.id }
        _progress.update { it + (song.id to 0) }
        // Submit in order with cancellation, but await the database write off the UI thread.
        val failure = "Couldn’t queue the download. Please try again."
        val operation = try {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(workName(song.id), ExistingWorkPolicy.REPLACE, request)
        } catch (_: Exception) {
            fail(song.id, request.id, failure)
            return
        }
        scope.launch {
            try {
                operation.await()
            } catch (_: Exception) {
                // fail checks the UUID so a delayed failure cannot cancel a newer request.
                fail(song.id, request.id, failure)
            }
        }
    }

    @Synchronized
    fun cancel(songId: String) {
        finishJob(songId)
        WorkManager.getInstance(context).cancelUniqueWork(workName(songId))
        _progress.update { it - songId }
    }

    @Synchronized
    fun remove(songId: String) {
        cancel(songId)
        val entry = _downloads.value[songId] ?: return
        if (persist(_downloads.value - songId)) File(entry.filePath).delete()
        _errors.update { it - songId }
    }

    @Synchronized
    fun clearAll() {
        jobs.edit().clear().apply()
        pending.edit().clear().apply()
        _queued.value = emptyMap()
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG + suffix)
        _progress.value = emptyMap()
        _errors.value = emptyMap()
        if (persist(emptyMap())) dir.listFiles()?.filter { it != indexFile }?.forEach { it.delete() }
    }

    private fun finishJob(songId: String) {
        jobs.edit().remove(songId).apply()
        pending.edit().remove(songId).apply()
        _queued.update { it - songId }
    }

    internal fun active(songId: String, job: UUID) = jobs.getString(songId, null) == job.toString()

    @Synchronized
    internal fun updateProgress(songId: String, job: UUID, percent: Int) {
        if (active(songId, job)) _progress.update { it + (songId to percent.coerceIn(-1, 99)) }
    }

    @Synchronized
    internal fun complete(song: Song, job: UUID, temp: File, quality: String?, bitrate: Int?) {
        if (!active(song.id, job)) return
        val previous = _downloads.value[song.id]
        publish(song, temp, System.currentTimeMillis(), quality, bitrate)
        previous?.let { File(it.filePath).delete() }
        finishJob(song.id)
        _progress.update { it - song.id }
        _errors.update { it - song.id }
    }

    private fun publish(song: Song, temp: File, timestamp: Long, quality: String? = null, bitrate: Int? = null) {
        val dest = File(dir, "${UUID.randomUUID()}.cache")
        if (!temp.renameTo(dest)) throw IOException("Couldn’t save download")
        val entry = DownloadedSong(song, dest.absolutePath, dest.length(), timestamp, quality, bitrate)
        if (!persist(_downloads.value + (song.id to entry))) {
            dest.delete()
            throw IOException("Couldn’t save download index")
        }
    }

    @Synchronized
    internal fun fail(songId: String, job: UUID, message: String) {
        if (!active(songId, job)) return
        finishJob(songId)
        _progress.update { it - songId }
        _errors.update { it + (songId to message) }
    }

    private fun persist(map: Map<String, DownloadedSong>): Boolean {
        return try {
            dir.mkdirs()
            val temp = File(dir, "index.json.tmp")
            temp.writeText(json.encodeToString(ListSerializer(DownloadedSong.serializer()), map.values.toList()))
            if (!temp.renameTo(indexFile)) throw IOException("Index rename failed")
            _downloads.value = map
            true
        } catch (_: IOException) {
            _errors.update { it + ("index" to "Couldn’t update offline library") }
            false
        }
    }

    private fun workName(songId: String) = "groove-download$suffix-$songId"

    companion object {
        const val TAG = "groove-download"
    }
}

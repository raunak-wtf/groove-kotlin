package com.groove.music.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.work.*
import com.groove.music.BuildConfig
import com.groove.music.GrooveApp
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class ReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val apk: String,
    val sha256: String,
    val sizeBytes: Long,
    val releaseSignature: String = "",
)

internal fun parseRelease(json: String): ReleaseInfo? = try {
    val info = Json { ignoreUnknownKeys = true }.decodeFromString(ReleaseInfo.serializer(), json)
    if (info.versionCode > 0 && info.versionName.length in 1..16 && info.apk.startsWith("/") &&
        info.sha256.matches(Regex("[0-9a-fA-F]{64}")) && info.sizeBytes > 0) info else null
} catch (_: Exception) { null }

sealed interface UpdateState {
    data object Hidden : UpdateState
    data class Available(val info: ReleaseInfo) : UpdateState
    data class Downloading(val read: Long, val total: Long) : UpdateState
    data class Ready(val info: ReleaseInfo, val file: File) : UpdateState
    data class Failed(val info: ReleaseInfo, val message: String) : UpdateState
}

/** Compares the served release with this build. Pure so the JVM suite can verify it. */
internal fun isNewerRelease(remote: Int, installed: Int): Boolean = remote > installed

internal fun shouldOffer(remote: Int, installed: Int, dismissed: Int, manual: Boolean) =
    isNewerRelease(remote, installed) && (manual || remote != dismissed)

/** A downloaded installer stays usable while checks run, until a newer one is offered. */
internal fun UpdateState.keepInstaller(remote: ReleaseInfo) = this is UpdateState.Ready &&
    (info.versionCode > remote.versionCode ||
        (info.versionCode == remote.versionCode && info.sha256 == remote.sha256))

internal fun updateProgressChanged(previous: Long, read: Long, total: Long) =
    read * 100 / total > previous * 100 / total

class AppUpdate(private val context: Context, private val baseUrl: String) {
    internal val ui = UiUpdates(context.getSharedPreferences("ui_updates", Context.MODE_PRIVATE))
    private val prefs = context.getSharedPreferences("app_update", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val files = UpdateFiles(context.filesDir)
    internal val cleanup = scope.launch {
        runCatching { files.clean(BuildConfig.VERSION_CODE) }
    }
    private val client = OkHttpClient.Builder().followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val req = chain.request()
            if (!updateDestination(req.url, req.tag(ReleaseInfo::class.java) != null))
                throw IOException("Unexpected update destination")
            chain.proceed(req)
        }.build()
    private val _states = MutableStateFlow<UpdateState>(restore())
    val states = _states.asStateFlow()
    private val base get() = baseUrl.trimEnd('/')

    private fun restore(): UpdateState {
        val saved = prefs.getString("release", null)?.let(::parseRelease)?.takeIf { it.trusted() } ?: return UpdateState.Hidden
        return if (isNewerRelease(saved.versionCode, BuildConfig.VERSION_CODE) &&
            saved.versionCode != prefs.getInt("dismissed", 0)) UpdateState.Available(saved)
            else UpdateState.Hidden
    }

    private val checks = Mutex()
    private var lastSuccess: Long? = null

    fun refresh() {
        scope.launch { check() }
    }

    suspend fun check(manual: Boolean = false): String = withContext(Dispatchers.IO) {
        checks.withLock {
            val app = context.applicationContext as GrooveApp
            if (app.connectivity.offline) return@withLock "Go online to check for updates"
            if (_states.value is UpdateState.Downloading) return@withLock "Update downloading"
            val now = android.os.SystemClock.elapsedRealtime()
            if (!manual && lastSuccess?.let { now - it < 60_000 } == true) return@withLock ""
            try {
                val request = Request.Builder().url("$base/api/app/latest?build=${BuildConfig.VERSION_CODE}").build()
                val info = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val source = response.body.source()
                    if (source.request(32769L)) return@use null
                    val body = source.readUtf8()
                    parseRelease(body)?.takeIf { it.trusted() }?.also { ui.receive(body) }
                } ?: return@withLock "Couldn’t check for updates. Try again."
                lastSuccess = now
                withContext(Dispatchers.Main.immediate) {
                    val current = _states.value
                    if (current is UpdateState.Downloading) return@withContext "Update downloading"
                    if (current.keepInstaller(info)) return@withContext "Update ready to install"
                    val saved = prefs.edit().putString("release", Json.encodeToString(info))
                    if (manual) saved.remove("dismissed")
                    saved.apply()
                    when {
                        shouldOffer(info.versionCode, BuildConfig.VERSION_CODE, prefs.getInt("dismissed", 0), manual) -> {
                            _states.value = UpdateState.Available(info)
                            "Groove ${info.versionName} is available"
                        }
                        else -> {
                            _states.value = UpdateState.Hidden
                            "Groove is up to date"
                        }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { "Couldn’t check for updates. Try again." }
        }
    }

    fun download(info: ReleaseInfo) {
        val current = _states.value
        if (current is UpdateState.Downloading || current is UpdateState.Ready ||
            !isNewerRelease(info.versionCode, BuildConfig.VERSION_CODE)) return
        if (!_states.compareAndSet(current, UpdateState.Downloading(0, info.sizeBytes))) return
        scope.launch {
            val target = files.apk(info.versionCode)
            val temp = files.partial(info.versionCode)
            try {
                if (!info.trusted()) throw IOException("Unverified update notice")
                cleanup.join()
                files.prepare()
                if (target.trustedInstaller(context, info)) {
                    _states.value = UpdateState.Ready(info, target)
                    launchInstaller(target)
                    return@launch
                }
                if (target.exists() && !target.delete()) throw IOException("Cannot replace update")
                PlaybackPriority.yieldForAudio(6_000)
                val request = Request.Builder().url("$base${info.apk}").tag(ReleaseInfo::class.java, info).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val declared = response.body.contentLength()
                    if (declared >= 0 && declared != info.sizeBytes) throw IOException("Incorrect download size")
                    val total = info.sizeBytes
                    var read = 0L
                    temp.outputStream().use { output ->
                        response.body.byteStream().use { input ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (read + count > total) throw IOException("Update too large")
                                output.write(buffer, 0, count)
                                val previous = read
                                read += count
                                if (updateProgressChanged(previous, read, total)) {
                                    _states.value = UpdateState.Downloading(read, total)
                                    if (read < total) PlaybackPriority.yieldForAudio(600)
                                }
                            }
                        }
                    }
                    if (read != info.sizeBytes) throw IOException("Incomplete download")
                    if (!temp.renameTo(target)) throw IOException("Cannot save update")
                    if (!target.trustedInstaller(context, info)) {
                        target.delete()
                        throw IOException("Update signature or package verification failed")
                    }
                    runCatching { files.clean(BuildConfig.VERSION_CODE, target) }
                    _states.value = UpdateState.Ready(info, target)
                    launchInstaller(target)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                runCatching { temp.delete() }
                _states.value = UpdateState.Failed(info, e.message ?: "Download failed")
            }
        }
    }

    fun canInstall() = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun openInstallSettings() {
        if (Build.VERSION.SDK_INT >= 26) runCatching {
            context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun install(file: File) {
        val ready = _states.value as? UpdateState.Ready ?: return
        if (file != ready.file) return
        scope.launch {
            if (!file.trustedInstaller(context, ready.info)) {
                _states.compareAndSet(ready, UpdateState.Failed(ready.info, "Update failed verification"))
            } else if (_states.value == ready) launchInstaller(file)
        }
    }

    private fun launchInstaller(file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun dismiss(info: ReleaseInfo) {
        prefs.edit().putInt("dismissed", info.versionCode).apply()
        if (_states.value.let { it !is UpdateState.Ready && it !is UpdateState.Downloading })
            _states.value = UpdateState.Hidden
    }
}

/** Keep the process alive until the single startup cleanup finishes after an upgrade. */
class UpdateInstalledReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val cleanup = (context.applicationContext as GrooveApp).updater.cleanup
        val pending = goAsync()
        cleanup.invokeOnCompletion { pending.finish() }
    }
}

/** Background version check. Enqueued every three hours while any network exists. */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? GrooveApp ?: return Result.failure()
        app.updater.check()
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("app-update-check",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequest.Builder(UpdateCheckWorker::class.java, 3, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build())
        }
    }
}

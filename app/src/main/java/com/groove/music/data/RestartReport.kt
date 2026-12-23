package com.groove.music.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.groove.music.BuildConfig
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun reportedReason(value: String): String? = value.trim()
    .takeIf { it.matches(Regex("[A-Za-z0-9_,. -]{1,80}")) }

// Read only the last boot reason exposed to ordinary apps. Some vendors restrict both properties.
private fun bootReason(key: String): String? = runCatching {
    val process = ProcessBuilder("/system/bin/getprop", key).start()
    try {
        if (!process.waitFor(1, TimeUnit.SECONDS) || process.exitValue() != 0) null
        else process.inputStream.bufferedReader().use { reportedReason(it.readLine().orEmpty()) }
    } finally {
        process.destroy()
    }
}.getOrNull()

internal suspend fun restartReport(context: Context) = withContext(Dispatchers.IO) {
    val minutes = SystemClock.elapsedRealtime() / 60000
    val reason = bootReason("sys.boot.reason") ?: bootReason("ro.boot.bootreason")
    buildString {
        appendLine("Groove ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MODEL}")
        appendLine("Device uptime · ${minutes / 60} h ${minutes % 60} min")
        appendLine("Last device boot · ${reason ?: "Reason unavailable"}")
        if (Build.VERSION.SDK_INT >= 30) {
            val exit = runCatching {
                context.getSystemService(ActivityManager::class.java)
                    .getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull()
            }.getOrNull()
            if (exit != null) {
                appendLine("Last Groove exit · Android code ${exit.reason} · ${java.util.Date(exit.timestamp)}")
                appendLine("App exits and tablet restarts are separate events.")
            }
        }
        append("This report stays on this device.")
    }
}

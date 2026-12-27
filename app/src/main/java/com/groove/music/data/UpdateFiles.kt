package com.groove.music.data

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest

/** Private FileProvider directory. Never enumerate shared storage or follow links. */
internal class UpdateFiles(filesDir: File) {
    private val dir = File(filesDir, "updates")
    private val name = Regex("""Groove-([1-9][0-9]*)\.(apk|part)""")

    fun apk(build: Int) = File(dir, "Groove-$build.apk")
    fun partial(build: Int) = File(dir, "Groove-$build.part")

    fun prepare() {
        check(dir.mkdirs() || Files.isDirectory(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            "Update storage unavailable"
        }
    }

    // Run before allowing a writer. Only the newest uninstalled APK may still
    // be in use by Android's installer. Partial transfers cannot be resumed.
    fun clean(installed: Int, ready: File? = null) {
        if (!Files.isDirectory(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) return
        val candidates = dir.listFiles()?.mapNotNull { file ->
            val match = name.matchEntire(file.name) ?: return@mapNotNull null
            val build = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return@mapNotNull null
            file to build
        } ?: return
        val pending = ready ?: candidates.filter { (file, build) -> build > installed && file.extension == "apk" }
            .maxByOrNull { it.second }?.first
        candidates.forEach { (file, _) -> if (file != pending) file.delete() }
    }
}

internal fun File.matchesRelease(info: ReleaseInfo): Boolean {
    if (!Files.isRegularFile(toPath(), LinkOption.NOFOLLOW_LINKS) || length() != info.sizeBytes) return false
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().buffered().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }.equals(info.sha256, ignoreCase = true)
}

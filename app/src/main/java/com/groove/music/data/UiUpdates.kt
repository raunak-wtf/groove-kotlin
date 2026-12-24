package com.groove.music.data

import android.content.SharedPreferences
import com.groove.music.BuildConfig
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

@Serializable
internal data class UiOptions(
    val quickCreate: List<String> = listOf("blend", "jam", "playlist", "games"),
    val dock: List<String> = listOf("home", "search", "chat", "library", "settings"),
    val dockWidth: Int = 288,
    val dockHeight: Int = 48,
    val iconSize: Int = 23,
    val indicatorHeight: Int = 36,
    val slideMs: Int = 190,
    val accent: String = "groove",
    val miniCover: Int = 46,
    val miniGap: Int = 8,
    val previousFrom: Int = 338,
    val spotlight: Boolean = true,
    val carouselMs: Int = 6500,
    val quickPicks: Int = 16,
    val shelves: List<String> = listOf("daily", "repeat", "discover", "radar", "mood", "radio", "trending", "new"),
    val searchDelayMs: Int = 250,
    val externalDelayMs: Int = 450,
) {
    fun valid(): Boolean {
        val defaults = UiOptions()
        return quickCreate.distinct() == quickCreate && defaults.quickCreate.containsAll(quickCreate) &&
            dock.sorted() == defaults.dock.sorted() && dockWidth in 260..400 &&
            dockHeight in 48..64 && iconSize in 20..28 && indicatorHeight in 30..44 &&
            slideMs in 0..400 && accent in listOf("groove", "mint", "peach") &&
            miniCover in 36..52 && miniGap in 2..12 && previousFrom in 324..460 &&
            carouselMs in 3500..20000 && quickPicks in 4..24 &&
            shelves.distinct() == shelves && "trending" in shelves && defaults.shelves.containsAll(shelves) &&
            searchDelayMs in 150..750 && externalDelayMs in 300..1200
    }
}

@Serializable
internal data class UiRelease(
    val schema: Int, val revision: Int, val minBuild: Int, val maxBuild: Int,
    val rollout: Int, val ui: UiOptions,
) {
    fun eligible(build: Int, previous: Int) = schema == 1 && revision > previous &&
        minBuild >= 50 && build in minBuild..maxBuild && rollout in 0..100 && ui.valid()
}

@Serializable
private data class SignedUi(val payload: String, val signature: String)

private const val PIN = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEwa3RUZQUR5skkLrOdMBg24Xf6udQWUDA3xJhI0p/gKLY160ZYop366ZT79gD++LWF85RoQBuWoUP7DXKlnl9pA=="

// Verify exact bytes before interpreting any remote fields. Never load executable content.
internal fun verifiedUi(raw: String, build: Int, previous: Int): UiRelease? = try {
    require(raw.length <= 10000)
    val signed = Json.decodeFromString<SignedUi>(raw)
    require(signed.payload.length <= 8192 && signed.signature.length <= 128)
    val base64 = Base64.getDecoder()
    val data = base64.decode(signed.payload)
    val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(base64.decode(PIN)))
    val verifier = Signature.getInstance("SHA256withECDSA")
    verifier.initVerify(key)
    verifier.update(data)
    require(verifier.verify(base64.decode(signed.signature)))
    Json.decodeFromString<UiRelease>(data.decodeToString()).takeIf { it.eligible(build, previous) }
} catch (_: Exception) { null }

internal data class UiState(val enabled: Boolean = true, val revision: Int = 0, val options: UiOptions = UiOptions())

internal class UiUpdates(private val prefs: SharedPreferences) {
    private val build = BuildConfig.VERSION_CODE
    private val bucket = prefs.getInt("bucket", -1).takeIf { it in 0..99 }
        ?: kotlin.random.Random.nextInt(100).also { prefs.edit().putInt("bucket", it).apply() }
    private var latest = prefs.getString("signed", null)?.let { verifiedUi(it, build, 0) }

    private fun current() = effectiveUi(latest, bucket, prefs.getBoolean("enabled", true))

    private val mutable = MutableStateFlow(current())
    val state = mutable.asStateFlow()

    @Synchronized fun enable(enabled: Boolean) {
        prefs.edit().putBoolean("enabled", enabled).apply()
        mutable.value = current()
    }

    @Synchronized fun receive(manifest: String) {
        if (!mutable.value.enabled) return
        val raw = runCatching { Json.parseToJsonElement(manifest).jsonObject["uiUpdate"]?.toString() }.getOrNull() ?: return
        if (latest != null && raw == prefs.getString("signed", null)) return
        val next = verifiedUi(raw, build, latest?.revision ?: 0) ?: return
        prefs.edit().putString("signed", raw).apply()
        latest = next
        mutable.value = current()
    }
}

internal fun effectiveUi(latest: UiRelease?, bucket: Int, enabled: Boolean): UiState {
    val applied = latest?.takeIf { enabled && bucket in 0 until it.rollout }
    return UiState(enabled, applied?.revision ?: 0, applied?.ui ?: UiOptions())
}

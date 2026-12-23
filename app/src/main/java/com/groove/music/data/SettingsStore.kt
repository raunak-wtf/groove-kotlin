package com.groove.music.data

import android.content.Context
import com.groove.music.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("groove_settings", Context.MODE_PRIVATE)

    private val _baseUrl = MutableStateFlow(normalizeUrl(prefs.getString("base_url", null) ?: BuildConfig.GROOVE_BASE_URL))
    val baseUrl: StateFlow<String> = _baseUrl

    private val _theme = MutableStateFlow(prefs.getString("theme", "dark") ?: "dark")
    val theme: StateFlow<String> = _theme

    private val _dynamicColor = MutableStateFlow(prefs.getBoolean("dynamic_color", true))
    val dynamicColor: StateFlow<Boolean> = _dynamicColor

    private val _dataSaver = MutableStateFlow(prefs.getBoolean("data_saver", false))
    val dataSaver: StateFlow<Boolean> = _dataSaver

    private val _wifiOnlyDownloads = MutableStateFlow(prefs.getBoolean("wifi_only_downloads", true))
    val wifiOnlyDownloads: StateFlow<Boolean> = _wifiOnlyDownloads

    private val _autoplay = MutableStateFlow(prefs.getBoolean("autoplay", true))
    val autoplay: StateFlow<Boolean> = _autoplay

    private val _playbackSpeed = MutableStateFlow(prefs.getFloat("playback_speed", 1f))
    val playbackSpeed: StateFlow<Float> = _playbackSpeed

    private val _skipSilence = MutableStateFlow(prefs.getBoolean("skip_silence", false))
    val skipSilence: StateFlow<Boolean> = _skipSilence

    private val _youtubeQuality = MutableStateFlow(
        YouTubeQuality.entries.firstOrNull {
            it.name.equals(prefs.getString("youtube_quality", null), ignoreCase = true)
        } ?: YouTubeQuality.HIGH,
    )
    val youtubeQuality: StateFlow<YouTubeQuality> = _youtubeQuality

    private val _stopMusicOnTaskClear = MutableStateFlow(prefs.getBoolean("stop_music_on_task_clear", false))
    val stopMusicOnTaskClear: StateFlow<Boolean> = _stopMusicOnTaskClear

    fun setBaseUrl(value: String) {
        val normalized = normalizeUrl(value)
        prefs.edit().putString("base_url", normalized).apply()
        _baseUrl.value = normalized
    }

    fun setTheme(value: String) {
        prefs.edit().putString("theme", value).apply()
        _theme.value = value
    }

    fun setDynamicColor(value: Boolean) {
        prefs.edit().putBoolean("dynamic_color", value).apply()
        _dynamicColor.value = value
    }

    fun setDataSaver(value: Boolean) {
        prefs.edit().putBoolean("data_saver", value).apply()
        _dataSaver.value = value
    }

    fun setWifiOnlyDownloads(value: Boolean) {
        prefs.edit().putBoolean("wifi_only_downloads", value).apply()
        _wifiOnlyDownloads.value = value
    }

    fun setAutoplay(value: Boolean) {
        prefs.edit().putBoolean("autoplay", value).apply()
        _autoplay.value = value
    }

    fun setPlaybackSpeed(value: Float) {
        val clamped = value.coerceIn(0.5f, 2f)
        prefs.edit().putFloat("playback_speed", clamped).apply()
        _playbackSpeed.value = clamped
    }

    fun setSkipSilence(value: Boolean) {
        prefs.edit().putBoolean("skip_silence", value).apply()
        _skipSilence.value = value
    }

    fun setYouTubeQuality(value: YouTubeQuality) {
        prefs.edit().putString("youtube_quality", value.name).apply()
        _youtubeQuality.value = value
    }

    fun setStopMusicOnTaskClear(value: Boolean) {
        prefs.edit().putBoolean("stop_music_on_task_clear", value).apply()
        _stopMusicOnTaskClear.value = value
    }

    fun savePlayerState(json: String) {
        prefs.edit().putString("player_state", json).apply()
    }

    fun loadPlayerState(): String? = prefs.getString("player_state", null)

    fun clearPlayerState() {
        prefs.edit().remove("player_state").apply()
    }

    companion object {
        fun normalizeUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return BuildConfig.GROOVE_BASE_URL
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed
            else "https://$trimmed"
        }
    }
}

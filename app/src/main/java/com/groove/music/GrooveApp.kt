package com.groove.music

import android.app.Application
import android.content.Context
import com.groove.music.data.DownloadStore
import com.groove.music.data.GrooveApi
import com.groove.music.data.HomeRepository
import com.groove.music.data.RecentSearchStore
import com.groove.music.data.SessionStore
import com.groove.music.data.SettingsStore
import com.groove.music.data.TasteMaker
import com.groove.music.playback.PlayerController
import kotlinx.serialization.json.Json

internal fun downloadSuffix(id: String?, original: String): String = when {
    id.isNullOrBlank() -> "_guest"
    id == original -> ""
    else -> "_" + java.util.UUID.nameUUIDFromBytes(id.toByteArray())
}

class AppContainer(private val context: GrooveApp) {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }
    internal val connectivity = context.connectivity
    val settings = SettingsStore(context)
    val session = SessionStore(context, json)
    val okHttpClient = GrooveApi.defaultClient(session) { connectivity.offline }
    val api = GrooveApi(settings, session, okHttpClient, json) { connectivity.offline }
    internal val listening = com.groove.music.data.TasteSession(api, session)
    val home = HomeRepository(api, session, json)
    private var searches: Pair<String, RecentSearchStore>? = null
    val recent: RecentSearchStore
        @Synchronized get() {
            val suffix = downloadSuffix(session.session.value?.user?.id, "")
            return searches?.takeIf { it.first == suffix }?.second
                ?: RecentSearchStore(context, json, suffix).also { searches = suffix to it }
        }
    private var recommendations: Pair<RecentSearchStore, TasteMaker>? = null
    val taste: TasteMaker
        @Synchronized get() {
            val store = recent
            return recommendations?.takeIf { it.first === store }?.second
                ?: TasteMaker(store, api, { connectivity.offline }) { downloads.downloads.value }
                    .also { recommendations = store to it }
        }
    // Only an authenticated upgrade can attribute the original device-wide index.
    private val owners = context.getSharedPreferences("download_owners", Context.MODE_PRIVATE)
    private val originalOwner = owners.getString("original", null) ?: run {
        val owner = session.session.value?.user?.id.orEmpty()
        owners.edit().putString("original", owner).apply()
        owner
    }
    private val stores = mutableMapOf<String, DownloadStore>()
    val downloads: DownloadStore
        @Synchronized get() {
            val id = session.session.value?.user?.id
            val suffix = downloadSuffix(id, originalOwner)
            return stores.getOrPut(suffix) { DownloadStore(context, settings, json, suffix) }
        }
    private val playback = lazy { PlayerController(context, this) }
    val player by playback
    internal fun activePlayer() = if (playback.isInitialized()) player else null
    internal val update get() = context.updater
}

// WorkManager can start the process without a visible activity. Keep the updater
// independent of the media service, and account keys.
class GrooveApp : Application() {
    internal val connectivity by lazy { com.groove.music.data.Connectivity(this) }
    internal val updater by lazy { com.groove.music.data.AppUpdate(this, "https://groove.raunak.wtf") }
    val container by lazy { AppContainer(this) }
}

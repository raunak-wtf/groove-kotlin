package com.groove.music.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private const val HOST = "games.raunak.wtf"
private val hosts = setOf(HOST, "pocket-play-rooms.lovable.app")
private val slugPattern = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
private val roomPattern = Regex("[A-Za-z0-9]{6}")

internal fun gameOrigin(value: String): Boolean {
    val uri = value.toHttpUrlOrNull() ?: return false
    return uri.isHttps && uri.host in hosts && uri.port == 443 && uri.username.isEmpty() && uri.password.isEmpty()
}

// The remote multiplayer API and fonts may supply resources, never top-level pages.
private val gameResources = setOf(
    "c--6ecbd6de-ec9c-44cb-a128-af1eb8870e47-prod.lovable.cloud",
    "fonts.googleapis.com", "fonts.gstatic.com",
)
internal fun gameRequestAllowed(value: String, mainFrame: Boolean): Boolean {
    if (gameOrigin(value)) return true
    if (mainFrame) return false
    val uri = value.toHttpUrlOrNull() ?: return false
    return uri.isHttps && uri.host in gameResources && uri.port == 443 &&
        uri.username.isEmpty() && uri.password.isEmpty()
}

internal data class GameLink(val slug: String, val room: String? = null) {
    fun share() = "https://$HOST/games/play?game=$slug&room=${requireNotNull(room)}"

    companion object {
        fun parse(value: String, requireRoom: Boolean = true): GameLink? {
            if (value.length > 1024 || !gameOrigin(value)) return null
            val url = value.toHttpUrlOrNull() ?: return null
            val path = url.pathSegments
            val slug = when {
                url.encodedPath == "/games/play" -> url.queryParameterValues("game").singleOrNull()
                path.size == 3 && path[0] == "game" && path[2] == "play" -> path[1]
                else -> null
            } ?: return null
            if (slug.length > 64 || !slugPattern.matches(slug)) return null
            val rooms = url.queryParameterValues("room")
            if (rooms.isEmpty() && !requireRoom) return GameLink(slug)
            val code = rooms.singleOrNull()?.takeIf(roomPattern::matches) ?: return null
            return GameLink(slug, code.uppercase())
        }
    }
}

@Serializable
internal data class Game(
    val slug: String, val name: String, val avatar_url: String, val category: String = "",
    val min_players: Int, val max_players: Int, val orientation: String = "portrait",
    val start_url: String, val is_active: Boolean, val modes: List<String> = listOf("multiplayer"),
) {
    fun valid() = GameLink.parse(start_url, false) == GameLink(slug) && gameOrigin(avatar_url) &&
        orientation in listOf("portrait", "landscape") && min_players in 1..max_players &&
        name.isNotBlank() && name.length <= 80

    fun launch(name: String, room: String?, solo: Boolean): String {
        require(valid() && is_active && (room == null || roomPattern.matches(room)))
        require(!solo || (room == null && "solo" in modes))
        return requireNotNull(start_url.toHttpUrlOrNull()).newBuilder()
            .removeAllQueryParameters("room").removeAllQueryParameters("mode")
            .setQueryParameter("name", name.trim().take(64).ifEmpty { "Guest" })
            .apply {
                if (room != null) addQueryParameter("room", room)
                if (solo) addQueryParameter("mode", "solo")
            }.build().toString()
    }
}

@Serializable internal data class GameFriend(
    val conversation: String, val name: String, val online: Boolean, val game: String? = null,
)
@Serializable internal data class GameFriends(val friends: List<GameFriend>)

internal object GameCatalog {
    private val json = Json { ignoreUnknownKeys = true }
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).callTimeout(10, TimeUnit.SECONDS).build()
    }

    fun decode(raw: String) = json.decodeFromString<List<Game>>(raw)
        .filter(Game::valid).distinctBy(Game::slug).take(100).also { require(it.isNotEmpty()) }

    suspend fun load(context: Context, force: Boolean, cached: (List<Game>) -> Unit): List<Game> {
        val prefs = context.getSharedPreferences("games_catalog", Context.MODE_PRIVATE)
        val saved = withContext(Dispatchers.IO) {
            runCatching { decode(prefs.getString("data", null).orEmpty()) }.getOrNull()
        }
        if (saved != null) {
            cached(saved)
            if (!force && System.currentTimeMillis() - prefs.getLong("at", 0) in 0L..900000L) return saved
        }
        return withContext(Dispatchers.IO) {
            client.newCall(Request.Builder().url("https://$HOST/games").build()).execute().use {
                check(it.isSuccessful && !it.body.source().request(262145))
                val raw = it.body.string()
                val games = decode(raw)
                prefs.edit().putString("data", raw).putLong("at", System.currentTimeMillis()).apply()
                games
            }
        }
    }
}

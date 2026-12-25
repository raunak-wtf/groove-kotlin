package com.groove.music.ui

import android.content.res.AssetManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.groove.music.data.GameLink
import com.groove.music.data.gameOrigin
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

// Resolve only the play shell and exact client filenames. Room sockets, API
// traffic and external navigation keep their usual transport and origin.
internal object BundledGames {
    private val games = setOf("blockcraft", "chess", "tic-tac-toe", "ludo", "snakes-and-ladders")
    private val file = Regex("/assets/[a-zA-Z0-9_.-]+\\.(js|css|woff2)")

    fun supported(slug: String) = slug in games

    fun asset(url: String, slug: String): String? {
        if (!supported(slug) || !gameOrigin(url)) return null
        val path = url.toHttpUrlOrNull()?.encodedPath ?: return null
        if (path == "/games/play" && GameLink.parse(url, false)?.slug == slug) return "arcade/play.html"
        return if (file.matches(path)) "arcade$path" else null
    }

    fun intercept(assets: AssetManager, request: WebResourceRequest, slug: String): WebResourceResponse? {
        if (request.method != "GET") return null
        val path = asset(request.url.toString(), slug) ?: return null
        val type = when (path.substringAfterLast('.')) {
            "html" -> "text/html"
            "js" -> "text/javascript"
            "css" -> "text/css"
            "woff2" -> "font/woff2"
            else -> return null
        }
        val stream = try { assets.open(path) } catch (_: IOException) { return null }
        return WebResourceResponse(type, if (type == "font/woff2") null else "UTF-8", 200, "OK",
            mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"), stream)
    }
}

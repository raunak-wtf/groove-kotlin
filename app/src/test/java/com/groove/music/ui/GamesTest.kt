package com.groove.music.ui

import com.groove.music.data.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class GamesTest {
    private val host = "https://games.raunak.wtf"
    private val list = GameCatalog.decode(javaClass.getResourceAsStream("/games.json")!!.bufferedReader().use { it.readText() })

    @Test fun browserRoomUsesTheCurrentGameAndSurvivesHandoff() {
        val game = list.first { it.slug == "chess" }
        val original = GameSession(game, "ABC123", false, GameTarget("chat", "Team", true))
        val json = kotlinx.serialization.json.Json
        val restored = json.decodeFromString<GameSession>(json.encodeToString(original))
        assertEquals(original, restored)
        assertEquals("ABC123", restored.activeRoom(null))
        assertEquals("DEF456", restored.activeRoom("$host/games/play?game=chess&room=def456"))
        assertNull(restored.activeRoom("$host/games/play?game=chess"))
        assertNull(restored.activeRoom("$host/games/play?game=ludo&room=ABC123"))
        assertNull(restored.activeRoom("https://example.com/game/chess/play?room=ABC123"))
        assertNull(restored.copy(solo = true).activeRoom("$host/game/chess/play?room=ABC123"))
    }

    @Test fun builtInGameIsRestrictedToItsPlayRouteAndPublicAssets() {
        val play = "$host/games/play?game=blockcraft&mode=solo&name=Guest"
        assertEquals("arcade/play.html", BundledGames.asset(play, "blockcraft"))
        assertEquals("arcade/play.html", BundledGames.asset("$host/games/play?game=chess&room=ABC123", "chess"))
        assertEquals("arcade/assets/index-A_x.js", BundledGames.asset("$host/assets/index-A_x.js", "chess"))
        assertEquals("arcade/assets/games_.play-XX.js", BundledGames.asset("$host/assets/games_.play-XX.js", "chess"))
        val client = java.io.File("src/main/assets/arcade/assets").listFiles().orEmpty()
        assertTrue(client.isNotEmpty())
        client.forEach { file -> assertEquals("arcade/assets/${file.name}", BundledGames.asset("$host/assets/${file.name}", "blockcraft")) }
        assertNull(BundledGames.asset(play, "chess"))
        assertNull(BundledGames.asset(play, "future-game"))
        for (url in listOf("https://example.org/assets/index.js", "$host/assets/../private.js",
            "$host/assets/sub/main.js", "$host/assets/x%2fy.js", "$host/api/session")) {
            assertNull(BundledGames.asset(url, "blockcraft"))
        }
    }

    @Test fun framePreservesGameParametersAndOnlyLoadsTrustedGames() {
        val solo = list.first { it.slug == "blockcraft" }
        val url = solo.launch("A & B \"<test>", null, true)
        val frame = gameFrame(url)
        assertTrue(frame.contains("mode=solo"))
        assertFalse(frame.contains("<test>"))
        assertEquals(url, frame.substringAfter("src=\"").substringBefore("\"").replace("&amp;", "&"))
        assertTrue(gameFrame(solo.launch("A", "ABC123", false)).contains("room=ABC123"))
        assertTrue(runCatching { gameFrame("https://example.org/games/play?game=chess") }.isFailure)
        assertTrue(runCatching { gameFrame("javascript:alert(1)") }.isFailure)
    }

    @Test fun liveCatalogAndGuestRouting() {
        assertEquals(5, list.size)
        val chess = list.first { it.slug == "chess" }
        val name = "A & B + १२"
        val uri = chess.launch(name, "ABC123", false).toHttpUrl()
        assertEquals("chess", uri.queryParameter("game"))
        assertEquals(name, uri.queryParameter("name"))
        assertEquals("ABC123", uri.queryParameter("room"))
        val solo = list.first { it.slug == "blockcraft" }
        assertEquals("landscape", solo.orientation)
        assertEquals("solo", solo.launch(name, null, true).toHttpUrl().queryParameter("mode"))
        assertTrue(runCatching { chess.copy(is_active = false).launch(name, null, false) }.isFailure)
    }

    @Test fun invitesAreCanonicalAndDoNotForwardAnotherPersonsName() {
        val invite = GameLink("chess", "ABC123")
        assertEquals(invite, GameLink.parse("https://pocket-play-rooms.lovable.app/game/chess/play?room=abc123&name=Alex"))
        assertEquals(invite, GameLink.parse(invite.share()))
        assertFalse(invite.share().contains("name="))
        for (url in listOf("https://games.raunak.wtf.evil.invalid", "http://games.raunak.wtf",
            "https://user@games.raunak.wtf", "https://games.raunak.wtf:8080")) {
            assertNull(GameLink.parse("$url/game/chess/play?room=ABC123"))
        }
        for (code in listOf("abc", "1234567", "ABC123&room=XYZ456", "a%20b123")) {
            assertNull(GameLink.parse("$host/games/play?game=chess&room=$code"))
        }
    }

    @Test fun playbackMenuIncludesAllActions() {
        val data = javaClass.getResourceAsStream("/ota-v4.json")!!.bufferedReader().use { it.readText() }
        val actions = requireNotNull(verifiedUi(data, 53, 3)).ui.quickCreate
        assertEquals(listOf("blend", "jam", "playlist", "games"), actions)
    }

    @Test fun gamesUpdateIsGatedOnNativeSupport() {
        val data = javaClass.getResourceAsStream("/ota-v3.json")!!.bufferedReader().use { it.readText() }
        assertNull(verifiedUi(data, 51, 0))
        assertTrue(requireNotNull(verifiedUi(data, 52, 0)).ui.quickCreate.contains("games"))
    }
}

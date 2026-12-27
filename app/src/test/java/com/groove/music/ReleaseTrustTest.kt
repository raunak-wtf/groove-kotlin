package com.groove.music

import com.groove.music.data.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class ReleaseTrustTest {
    private val release = parseRelease(javaClass.getResourceAsStream("/signed-release.json")!!
        .bufferedReader().use { it.readText() })!!

    @Test fun onlySignedReleaseMetadataIsAccepted() {
        assertTrue(release.trusted())
        listOf(release.copy(versionCode = 999), release.copy(versionName = "0.42.9"),
            release.copy(sha256 = "a".repeat(64)), release.copy(apk = "/other.apk"),
            release.copy(sizeBytes = 128), release.copy(releaseSignature = ""),
            release.copy(releaseSignature = release.releaseSignature.reversed()))
            .forEach { assertFalse(it.trusted()) }
    }

    @Test fun requirePackageVersionAndCurrentSignerForEachAndroidGeneration() {
        val r = release.copy(versionCode = 63, versionName = "0.42.4")
        for (sdk in 26..37) {
            val pin = if (sdk >= 33) RELEASE_SIGNER else LEGACY_SIGNER
            assertTrue(r.matchesIdentity(sdk,"com.groove.music",63,"0.42.4",pin))
            assertFalse(r.matchesIdentity(sdk,"com.groove.music",63,"0.42.4",if (sdk >= 33) LEGACY_SIGNER else RELEASE_SIGNER))
            assertFalse(r.matchesIdentity(sdk,"other",63,"0.42.4",pin))
            assertFalse(r.matchesIdentity(sdk,"com.groove.music",62,"0.42.4",pin))
            assertFalse(r.matchesIdentity(sdk,"com.groove.music",63,"older",pin))
        }
    }

    @Test fun restrictEachUpdateHop() {
        assertTrue(updateDestination("https://groove.raunak.wtf/api/app/latest?build=63".toHttpUrl(),false))
        assertTrue(updateDestination("https://github.com/raunak-wtf/groove/releases/download/v1/Groove.apk".toHttpUrl(),true))
        assertTrue(updateDestination("https://release-assets.githubusercontent.com/a".toHttpUrl(),true))
        for (url in listOf("http://groove.raunak.wtf/api/app/latest", "https://user@github.com/raunak-wtf/groove/releases/download/x",
            "https://github.com/someone/else/releases/download/file", "https://groove.raunak.wtf.example/api/app/latest")) {
            assertFalse(updateDestination(url.toHttpUrl(),true))
            assertFalse(updateDestination(url.toHttpUrl(),false))
        }
    }

    @Test fun isolateGameNavigationFromResourceHosts() {
        assertTrue(gameRequestAllowed("https://games.raunak.wtf/games/play?game=chess",true))
        assertTrue(gameRequestAllowed("https://fonts.gstatic.com/font",false))
        assertFalse(gameRequestAllowed("https://fonts.gstatic.com/font",true))
        for (url in listOf("file:///private","http://games.raunak.wtf","https://games.raunak.wtf.other.org","https://groove.raunak.wtf/api")) {
            assertFalse(gameRequestAllowed(url,true))
            assertFalse(gameRequestAllowed(url,false))
        }
    }
}

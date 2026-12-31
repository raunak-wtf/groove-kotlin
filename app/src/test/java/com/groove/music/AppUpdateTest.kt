package com.groove.music

import com.groove.music.data.isNewerRelease
import com.groove.music.data.parseRelease
import com.groove.music.data.shouldOffer
import com.groove.music.data.UpdateState
import com.groove.music.data.keepInstaller
import com.groove.music.data.updateProgressChanged
import org.junit.Assert.*
import org.junit.Test

class AppUpdateTest {
    private val payload = """
        {"versionCode":25,"versionName":"0.25.0","apk":"/apk/Groove-0.25.0.apk",
         "sha256":"eadcd0d150077885e6248b7e12da650e818aab2b7db42336b7661e1a0ee31791",
         "sizeBytes":35297223,"notes":"whatever"}
    """.trimIndent()

    @Test fun parsesTheServedRelease() {
        val info = parseRelease(payload)!!
        assertEquals(25, info.versionCode)
        assertEquals("0.25.0", info.versionName)
        assertEquals("/apk/Groove-0.25.0.apk", info.apk)
        assertEquals(35297223L, info.sizeBytes)
    }

    @Test fun rejectsMalformedOrIncompleteReleases() {
        assertNull(parseRelease("not json"))
        assertNull(parseRelease("{}"))
        assertNull(parseRelease("""{"versionCode":0,"versionName":"0.1","apk":"/a.apk","sha256":"${"0".repeat(64)}","sizeBytes":1}"""))
        assertNull(parseRelease("""{"versionCode":25,"versionName":"0.25.0","apk":"a.apk","sha256":"${"0".repeat(64)}","sizeBytes":1}"""))
        assertNull(parseRelease("""{"versionCode":25,"versionName":"0.25.0","apk":"/a.apk","sha256":"short","sizeBytes":1}"""))
        assertNull(parseRelease("""{"versionCode":25,"versionName":"0.25.0","apk":"/a.apk","sha256":"${"g".repeat(64)}","sizeBytes":1}"""))
        assertNull(parseRelease("""{"versionCode":25,"versionName":"0.25.0","apk":"/a.apk","sha256":"${"0".repeat(64)}","sizeBytes":0}"""))
        assertNull(parseRelease("""{"versionCode":25,"versionName":"","apk":"/a.apk","sha256":"${"0".repeat(64)}","sizeBytes":1}"""))
    }

    @Test fun onlyStrictlyNewerBuildsPrompt() {
        assertTrue(isNewerRelease(25, 24))
        assertFalse(isNewerRelease(25, 25))
        assertFalse(isNewerRelease(24, 25))
    }

    @Test fun aReadyInstallerCannotHideTheNextFix() {
        val info = parseRelease(payload)!!
        val ready = UpdateState.Ready(info, java.io.File("test.apk"))
        assertTrue(ready.keepInstaller(info))
        assertTrue(ready.keepInstaller(info.copy(versionCode = 24)))
        assertFalse(ready.keepInstaller(info.copy(versionCode = 26)))
        assertFalse(ready.keepInstaller(info.copy(sha256 = "0".repeat(64))))
    }

    @Test fun updateProgressOnlyPublishesVisiblePercentageChanges() {
        val size = 25_501_358L
        val updates = (0L until size step 8192).count { previous ->
            updateProgressChanged(previous, minOf(size, previous + 8192), size)
        }
        assertEquals(100, updates)
    }

    @Test fun upgradeFrom026OfferedDespiteEarlierDismissal() {
        assertTrue(shouldOffer(34, 27, 33, false))
        assertFalse(shouldOffer(34, 27, 34, false))
    }

    @Test fun manualCheckCanReopenDismissedUpdateWithoutDowngrading() {
        assertTrue(shouldOffer(34, 27, 34, true))
        assertFalse(shouldOffer(34, 34, 34, true))
        assertFalse(shouldOffer(33, 34, 0, true))
    }
}

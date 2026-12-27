package com.groove.music

import com.groove.music.data.ReleaseInfo
import com.groove.music.data.UpdateFiles
import com.groove.music.data.matchesRelease
import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateFilesTest {
    @get:Rule val folder = TemporaryFolder()
    private fun files() = UpdateFiles(folder.root).apply { prepare() }

    @Test fun cleansEightUpgradesAndInterruptedDownloadsWithoutTouchingOtherFiles() {
        val files = files()
        for (build in 55..62) files.apk(build).writeText("apk")
        files.partial(63).writeText("partial")
        val other = File(folder.root, "updates/Other.apk").apply { writeText("unrelated") }
        val music = File(folder.root, "downloads/Groove-55.apk").apply {
            parentFile.mkdirs()
            writeText("offline")
        }
        val nested = File(folder.root, "updates/Groove-21.apk").apply { mkdir() }
        files.clean(62)
        files.clean(62)
        for (build in 55..62) assertFalse(files.apk(build).exists())
        assertFalse(files.partial(63).exists())
        assertEquals("offline", music.readText())
        assertEquals("unrelated", other.readText())
        assertTrue(nested.isDirectory)
    }

    @Test fun pendingInstallerSurvivesUntilInstalledAndCanBeVerifiedForReuse() {
        val files = files()
        val release = ReleaseInfo(63, "next", "/latest", "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", 3)
        files.apk(62).writeText("old")
        files.apk(63).writeText("abc")
        files.clean(61)
        assertFalse(files.apk(62).exists())
        assertTrue(files.apk(63).matchesRelease(release))
        files.apk(63).writeText("bad")
        assertFalse(files.apk(63).matchesRelease(release))
        files.clean(63)
        assertFalse(files.apk(63).exists())
    }

    @Test fun explicitlySelectedReleaseWinsEvenAfterServerRollback() {
        val files = files()
        files.apk(64).writeText("withdrawn")
        files.apk(63).writeText("ready")
        files.clean(62, files.apk(63))
        assertTrue(files.apk(63).exists())
        assertFalse(files.apk(64).exists())
    }

    @Test fun neverFollowsDirectoryLinks() {
        val other = folder.newFolder("unrelated")
        val keep = File(other, "Groove-60.apk").apply { writeText("keep") }
        Files.createSymbolicLink(File(folder.root, "updates").toPath(), other.toPath())
        UpdateFiles(folder.root).clean(62)
        assertTrue(keep.exists())
    }
}

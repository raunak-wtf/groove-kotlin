package com.groove.music.ui

import com.groove.music.data.*
import org.junit.Assert.*
import org.junit.Test

class UiUpdatesTest {
    private val raw = javaClass.getResourceAsStream("/ota-v1.json")!!.bufferedReader().use { it.readText() }

    @Test fun acceptsServerSignatureAndRejectsTampering() {
        val live = requireNotNull(verifiedUi(raw, 50, 0))
        assertEquals(6, live.ui.miniGap)
        for (field in listOf("payload", "signature")) {
            val i = raw.indexOf("\"$field\": \"") + field.length + 5
            assertNull(verifiedUi(raw.replaceRange(i, i + 1, if (raw[i] == 'a') "b" else "a"), 50, 0))
        }
        assertNull(verifiedUi("{}", 50, 0))
        assertNull(verifiedUi("x".repeat(10001), 50, 0))
    }

    @Test fun rejectsReplayAndIncompatibleBuilds() {
        assertNull(verifiedUi(raw, 50, 1))
        assertNull(verifiedUi(raw, 50, 9))
        assertNull(verifiedUi(raw, 49, 0))
        assertNull(verifiedUi(raw, 51, 0))
        val release = requireNotNull(verifiedUi(raw, 50, 0))
        assertFalse(release.copy(rollout = 110).eligible(50, 0))
        assertFalse(release.copy(schema = 2).eligible(50, 0))
    }

    @Test fun stageRollbackAndLocalOptOut() {
        val staged = requireNotNull(verifiedUi(raw, 50, 0)).copy(rollout = 10)
        assertEquals(1, effectiveUi(staged, 9, true).revision)
        assertEquals(UiOptions(), effectiveUi(staged, 10, true).options)
        assertEquals(UiOptions(), effectiveUi(staged, 0, false).options)
        assertEquals(UiOptions(), effectiveUi(staged.copy(rollout = 0), 0, true).options)
        assertEquals(1, effectiveUi(staged.copy(rollout = 100), 99, true).revision)
    }

    @Test fun navigationAndLimitsAreEnforced() {
        val ui = UiOptions()
        assertTrue(ui.valid())
        assertFalse(ui.copy(dock = ui.dock - "chat").valid())
        assertFalse(ui.copy(dock = ui.dock + "home").valid())
        assertFalse(ui.copy(dockHeight = 30).valid())
        assertFalse(ui.copy(searchDelayMs = 0).valid())
        assertFalse(ui.copy(shelves = listOf("unknown")).valid())
        val order = listOf("library", "chat", "home", "settings", "search")
        assertTrue(ui.copy(dock = order).valid())
        assertEquals(0, dockIndex("playlist/42", order))
        assertEquals(1, dockIndex("chat/42", order))
    }

    @Test fun signedCreateMenuOnlyAcceptsKnownActionsOnCompatibleBuilds() {
        val signed = javaClass.getResourceAsStream("/ota-v2.json")!!.bufferedReader().use { it.readText() }
        assertNull(verifiedUi(signed, 50, 0))
        val ui = requireNotNull(verifiedUi(signed, 51, 1)).ui
        assertEquals(listOf("blend", "jam", "playlist"), ui.quickCreate)
        assertTrue(ui.copy(quickCreate = emptyList()).valid())
        assertTrue(ui.copy(quickCreate = listOf("playlist", "jam")).valid())
        assertFalse(ui.copy(quickCreate = listOf("jam", "jam")).valid())
        assertFalse(ui.copy(quickCreate = listOf("settings")).valid())
    }
}

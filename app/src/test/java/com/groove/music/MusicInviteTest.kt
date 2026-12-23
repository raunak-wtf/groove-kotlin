package com.groove.music

import com.groove.music.data.*
import org.junit.Assert.*
import org.junit.Test

class MusicInviteTest {
    @Test fun readableInvitesRoundTrip() {
        for (room in MusicRoom.entries) {
            val invite = MusicInvite(room, "K9Z3AA", "After hours 🎵")
            assertEquals(invite, MusicInvite.parse(invite.message()))
            assertEquals("Two lines", MusicInvite.parse(invite.copy(name = "Two\nlines").message())?.name)
        }
    }

    @Test fun plainTextAndUntrustedTargetsCannotJoin() {
        listOf("K9Z3AA", "Groove Jam · invalid\nDemo", "Groove Jam · K9Z3AA\nA\nB",
            "Groove Blend · K9Z3AA\n", "Groove Jam · ../bad\nTitle",
            "Groove Player · K9Z3AA\nName").forEach { assertNull(MusicInvite.parse(it)) }
        assertFalse(isCatalogueTrack("yt:abcdefghijk"))
        assertTrue(isCatalogueTrack("d4d3f46a-f0f1-4f30-832a-b6b2d25e37a3"))
    }
}

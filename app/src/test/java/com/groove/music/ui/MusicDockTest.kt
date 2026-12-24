package com.groove.music.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicDockTest {
    @Test fun chatHasTheCenterSlot() {
        listOf("home", "search", "chat", "library", "settings").forEachIndexed { index, route ->
            assertEquals(index, dockIndex(route))
        }
    }

    @Test fun childScreensKeepTheirParentSelection() {
        assertEquals(0, dockIndex(null))
        assertEquals(2, dockIndex("chat/{id}"))
        for (route in listOf("playlist/{id}", "jam/{id}", "blend/{id}")) {
            assertEquals(3, dockIndex(route))
        }
    }
}

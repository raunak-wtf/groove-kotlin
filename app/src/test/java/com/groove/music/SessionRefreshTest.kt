package com.groove.music

import com.groove.music.data.Session
import com.groove.music.data.User
import com.groove.music.data.acceptsProfile
import org.junit.Assert.*
import org.junit.Test

class SessionRefreshTest {
    @Test fun profileResponseCannotOverwriteAnotherAccountOrNewerEdits() {
        val request = Session("first", User("a", "First"))
        val incoming = request.user.copy(name = "Updated")
        assertTrue(request.acceptsProfile(request, incoming))
        assertFalse(request.acceptsProfile(request, request.user))
        assertFalse(request.acceptsProfile(request, incoming.copy(id = "b")))
        assertFalse(request.copy(token = "second").acceptsProfile(request, incoming))
        assertFalse(request.copy(user = incoming.copy(name = "Edited")).acceptsProfile(request, incoming))
    }
}

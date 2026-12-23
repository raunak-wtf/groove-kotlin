package com.groove.music

import com.groove.music.data.AuthResponse
import com.groove.music.data.LinkedProvider
import com.groove.music.data.SignInOptions
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class GoogleLoginTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun olderServersKeepEmailAvailableWithoutNativeGoogle() {
        val options = json.decodeFromString<SignInOptions>("""{"email":true,"google":true}""")
        assertTrue(options.email)
        assertNull(options.googleServerClientId)
    }

    @Test fun serverCanEnableGoogleWithoutResetMail() {
        val options = json.decodeFromString<SignInOptions>("""{"googleServerClientId":"web-id","google":true}""")
        assertEquals("web-id", options.googleServerClientId)
        assertFalse(options.email)
    }

    @Test fun socialSessionAndLinkedAccountsDecode() {
        val auth = json.decodeFromString<AuthResponse>(
            """{"redirect":false,"token":"session","user":{"id":"1","name":"Alex","emailVerified":true}}"""
        )
        assertEquals("session", auth.token)
        assertEquals("1", auth.user?.id)
        val providers = json.decodeFromString<List<LinkedProvider>>(
            """[{"providerId":"credential"},{"providerId":"google","accountId":"2"}]"""
        )
        assertTrue(providers.any { it.providerId == "google" })
    }
}

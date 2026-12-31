package com.groove.music.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json

data class Session(val token: String, val user: User)

internal fun Session.acceptsProfile(requested: Session, incoming: User) =
    this == requested && user.id == incoming.id && user != incoming

/** Persists the bearer session token encrypted with an Android Keystore key. */
class SessionStore(
    context: Context,
    private val json: Json,
) {
    private val prefs = context.getSharedPreferences("groove_session", Context.MODE_PRIVATE)
    private val chatKeys = context.getSharedPreferences("private_chats", Context.MODE_PRIVATE)
    internal val chatCache = ChatCache(context, ::secretKey)

    internal fun privateCode(id: String): String? {
        val wrapped = chatKeys.getString(id, null) ?: return null
        check(!wrapped.startsWith("plain:"))
        return checkNotNull(decrypt(wrapped)).also { check(it.startsWith("$id:")) }.removePrefix("$id:")
    }

    internal fun savePrivateCode(id: String, code: String) {
        chatKey(code)
        check(chatKeys.edit().putString(id, encrypt("$id:$code")).commit())
    }

    internal val shelves = LibraryCache(context, ::secretKey)
    private val _session = MutableStateFlow(load())
    val session: StateFlow<Session?> = _session

    fun token(): String? = _session.value?.token

    @Synchronized fun save(token: String, user: User) {
        val encrypted = runCatching { encrypt(token) }.getOrNull()
        if (encrypted == null) {
            prefs.edit().clear().apply()
            _session.value = Session(token, user)
            return
        }
        prefs.edit()
            .putString("token", encrypted)
            .putString("user", json.encodeToString(User.serializer(), user))
            .apply()
        _session.value = Session(token, user)
    }

    @Synchronized fun updateUser(requested: Session, user: User) {
        val current = _session.value ?: return
        if (!current.acceptsProfile(requested, user)) return
        prefs.edit().putString("user", json.encodeToString(User.serializer(), user)).apply()
        _session.value = current.copy(user = user)
    }

    @Synchronized fun clear(expectedToken: String) {
        if (_session.value?.token != expectedToken) return
        prefs.edit().clear().apply()
        _session.value = null
    }

    private fun load(): Session? {
        val encrypted = prefs.getString("token", null) ?: return null
        val userJson = prefs.getString("user", null) ?: return null
        val token = decrypt(encrypted) ?: return null
        if (encrypted.startsWith("plain:")) {
            val replacement = runCatching { encrypt(token) }.getOrNull()
            prefs.edit().putString("token", replacement).apply()
        }
        val user = runCatching { json.decodeFromString(User.serializer(), userJson) }.getOrNull()
            ?: return null
        return Session(token, user)
    }

    @Synchronized private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(value: String): String {
        return run {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val body = Base64.encodeToString(cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
            "$iv:$body"
        }
    }

    private fun decrypt(value: String): String? {
        if (value.startsWith("plain:")) {
            return runCatching {
                String(Base64.decode(value.removePrefix("plain:"), Base64.DEFAULT))
            }.getOrNull()
        }
        return runCatching {
            val parts = value.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.DEFAULT)
            val body = Base64.decode(parts[1], Base64.DEFAULT)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(body))
        }.getOrNull()
    }

    private companion object {
        const val ALIAS = "groove_session_key"
    }
}

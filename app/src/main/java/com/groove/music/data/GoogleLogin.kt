package com.groove.music.data

import android.app.Activity
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
internal data class SignInOptions(
    val email: Boolean = false,
    val googleServerClientId: String? = null,
)

@Serializable
internal data class LinkedProvider(val providerId: String)

internal fun needsEmailProof(status: Int, message: String): Boolean =
    (status == 401 || status == 403) && message.replace('_', ' ').equals("account not linked", ignoreCase = true)

// This proof lives only in the sign-in composition, never in saved state or logs.
internal class PendingGoogle(val token: String, val nonce: String)
internal class GoogleVerificationRequired(val pending: PendingGoogle) : Exception()

internal suspend fun GrooveApi.chooseGoogleAccount(activity: Activity, clientId: String, link: Boolean = false): Boolean {
    val nonce = UUID.randomUUID().toString()
    val option = GetSignInWithGoogleOption.Builder(clientId).setNonce(nonce).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val credential = try {
        CredentialManager.create(activity).getCredential(activity, request).credential
    } catch (_: GetCredentialCancellationException) {
        return false
    } catch (_: NoCredentialException) {
        throw ApiException(0, "No Google account found. Add an account on this device or sign in with email.")
    } catch (_: GetCredentialException) {
        throw ApiException(0, "Google sign-in unavailable. Check Google Play services or use email.")
    }
    if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        throw ApiException(0, "Choose a Google account to continue.")
    }
    val idToken = try {
        GoogleIdTokenCredential.createFrom(credential.data).idToken
    } catch (_: Exception) {
        throw ApiException(0, "Couldn’t read the Google account. Try again.")
    }
    submitGoogle(idToken, nonce, link)
    return true
}

internal suspend fun clearGoogleSession(context: android.content.Context) {
    try {
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    } catch (_: ClearCredentialException) {
        // Signing out of Groove must still work without Play services.
    }
}

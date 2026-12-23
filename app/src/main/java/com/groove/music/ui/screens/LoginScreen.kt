package com.groove.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.VisualTransformation
import com.groove.music.data.SettingsStore
import com.groove.music.data.SignInOptions
import com.groove.music.data.chooseGoogleAccount
import com.groove.music.BuildConfig
import kotlinx.coroutines.CancellationException
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.groove.music.ui.LocalGrooveContainer
import com.groove.music.ui.components.GrooveLoading
import com.groove.music.ui.theme.GrooveCream
import kotlinx.coroutines.launch

@Composable
fun LoginScreen() {
    val container = LocalGrooveContainer.current
    val scope = rememberCoroutineScope()
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f),
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f),
        unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .16f),
    )
    val baseUrl by container.settings.baseUrl.collectAsState()
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var signUp by rememberSaveable { mutableStateOf(false) }
    var serverUrl by remember(baseUrl) { mutableStateOf(baseUrl) }
    var showServer by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var visible by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(SignInOptions()) }
    var pendingGoogle by remember(baseUrl) { mutableStateOf<com.groove.music.data.PendingGoogle?>(null) }
    var googleBusy by remember { mutableStateOf(false) }
    var challenge by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var seconds by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(seconds) {
        if (seconds > 0) {
            kotlinx.coroutines.delay(1000)
            seconds--
        }
    }
    fun submit(pin: String) {
        loading = true
        error = null
        notice = null
        scope.launch {
            try {
                container.settings.setBaseUrl(serverUrl)
                if (signUp) container.api.signUp(name, email, password, pin)
                else container.api.signIn(email, password, pin, pendingGoogle)
            } catch (e: com.groove.music.data.EmailCodeRequired) {
                challenge = true
                showServer = false
                code = ""
                seconds = 60
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Couldn’t sign in. Try again."
            } finally {
                loading = false
            }
        }
    }
    val activity = LocalActivity.current
    val official = SettingsStore.normalizeUrl(serverUrl) == BuildConfig.GROOVE_BASE_URL.trimEnd('/')
    LaunchedEffect(baseUrl) {
        options = try { container.api.signInOptions() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { SignInOptions() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .systemBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = CircleShape, color = GrooveCream, modifier = Modifier.size(52.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.MusicNote, null, tint = Color(0xFF241C60), modifier = Modifier.size(32.dp))
                    }
                }
                Text("Groove", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground)
            }
            Spacer(Modifier.height(28.dp))
            Surface(
                shape = RoundedCornerShape(34.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 0.dp,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        if (challenge) "Check your email" else if (signUp) "Create your account" else "Welcome back",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (challenge) {
                        Text("Enter the six-digit code sent to ${email.trim()}. It expires in 5 minutes.")
                        if (pendingGoogle != null) {
                            Text("This will also connect your matching Google account.")
                            TextButton(enabled = !loading, onClick = { pendingGoogle = null }) {
                                Text("Continue without linking Google")
                            }
                        }
                        OutlinedTextField(
                            value = code, onValueChange = { code = it.filter { c -> c in '0'..'9' }.take(6) },
                            enabled = !loading, label = { Text("Email code") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            shape = RoundedCornerShape(14.dp), colors = fieldColors, modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(enabled = !loading && seconds == 0, onClick = { submit("") }) {
                            Text(if (seconds > 0) "Resend in ${seconds}s" else "Resend code")
                        }
                    } else {
                    val clientId = options.googleServerClientId
                    if (official && baseUrl == SettingsStore.normalizeUrl(serverUrl) && activity != null && !clientId.isNullOrBlank()) {
                        FilledTonalButton(
                            enabled = !loading,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            onClick = {
                                loading = true
                                pendingGoogle = null
                                googleBusy = true
                                error = null
                                notice = null
                                scope.launch {
                                    try { container.api.chooseGoogleAccount(activity, clientId) }
                                    catch (e: com.groove.music.data.GoogleVerificationRequired) {
                                        pendingGoogle = e.pending
                                        signUp = false
                                        notice = "Sign in once with the same email, password and code to connect Google automatically."
                                    }
                                    catch (e: CancellationException) { throw e }
                                    catch (e: Exception) { error = e.message ?: "Google sign-in failed. Try again." }
                                    finally { loading = false; googleBusy = false }
                                }
                            },
                        ) {
                            if (googleBusy) GrooveLoading(Modifier.size(20.dp))
                            else Text("Continue with Google", fontWeight = FontWeight.Bold)
                        }
                        Text("or use your email", Modifier.align(Alignment.CenterHorizontally),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (signUp) {
                        OutlinedTextField(
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            enabled = !loading, value = name,
                            onValueChange = { name = it },
                            label = { Text("Display name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    OutlinedTextField(
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        enabled = !loading, value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        enabled = !loading, value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton({ visible = !visible }) {
                                Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    if (visible) "Hide password" else "Show password")
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!signUp && options.email && baseUrl == SettingsStore.normalizeUrl(serverUrl)) {
                        TextButton(enabled = !loading, onClick = {
                            error = null
                            notice = null
                            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
                                error = "Enter your email address first."
                            } else {
                                loading = true
                                scope.launch {
                                    try {
                                        container.api.requestPasswordReset(email)
                                        notice = "If this account exists, check your inbox for a reset link."
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { error = "Couldn’t request a reset. Try again later." }
                                    finally { loading = false }
                                }
                            }
                        }) { Text("Forgot password?") }
                    }
                    }
                    notice?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (error != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                error!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    Button(
                        onClick = {
                            if (email.isBlank() || password.isBlank() || (signUp && name.isBlank())) {
                                error = "Fill in all fields to continue."
                                return@Button
                            }
                            if (signUp && password.length !in 8..128) {
                                error = "Use 8–128 characters for your password."
                                return@Button
                            }
                            submit(if (challenge) code else "")
                        },
                        enabled = !loading && (!challenge || code.length == 6),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GrooveCream,
                            contentColor = Color(0xFF241C60),
                        ),
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                    ) {
                        if (loading && !googleBusy) {
                            GrooveLoading(Modifier.size(22.dp), color = Color(0xFF241C60))
                        } else {
                            Text(
                                if (challenge) "Verify and continue" else if (signUp) "Create account" else "Sign in",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            )
                        }
                    }
                    TextButton(
                        onClick = { if (challenge) { challenge = false; code = "" } else { pendingGoogle = null; signUp = !signUp }; error = null; notice = null; visible = false },
                        enabled = !loading,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(if (challenge) "Back to email" else if (signUp) "Already have an account? Sign in" else "New to Groove? Create an account")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("By continuing you agree to Groove’s terms and, when using YouTube, YouTube’s terms.", style = MaterialTheme.typography.bodySmall)
            LegalLinks()
            if (!challenge) TextButton(enabled = !loading, onClick = { pendingGoogle = null; showServer = !showServer }) {
                Text(
                    if (showServer) "Hide server settings" else "Server settings",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showServer) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            value = serverUrl,
                            enabled = !loading,
                            onValueChange = { serverUrl = it },
                            label = { Text("Groove server URL") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Use the HTTPS address of your Groove server. Saved when you sign in.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

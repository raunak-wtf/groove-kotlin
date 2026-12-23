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
    var password by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var signUp by rememberSaveable { mutableStateOf(false) }
    var serverUrl by remember(baseUrl) { mutableStateOf(baseUrl) }
    var showServer by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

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
                        if (signUp) "Create your account" else "Welcome back",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (signUp) {
                        OutlinedTextField(
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Display name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    OutlinedTextField(
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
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
                            loading = true
                            error = null
                            scope.launch {
                                try {
                                    container.settings.setBaseUrl(serverUrl)
                                    if (signUp) container.api.signUp(name, email, password)
                                    else container.api.signIn(email, password)
                                } catch (e: Exception) {
                                    error = e.message ?: "Couldn’t sign in. Try again."
                                } finally {
                                    loading = false
                                }
                            }
                        },
                        enabled = !loading,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GrooveCream,
                            contentColor = Color(0xFF241C60),
                        ),
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                    ) {
                        if (loading) {
                            GrooveLoading(Modifier.size(22.dp), color = Color(0xFF241C60))
                        } else {
                            Text(
                                if (signUp) "Create account" else "Sign in",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            )
                        }
                    }
                    TextButton(
                        onClick = { signUp = !signUp; error = null },
                        enabled = !loading,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(if (signUp) "Already have an account? Sign in" else "New to Groove? Create an account")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("By continuing you agree to Groove’s terms and, when using YouTube, YouTube’s terms.", style = MaterialTheme.typography.bodySmall)
            LegalLinks()
            TextButton(onClick = { showServer = !showServer }) {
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

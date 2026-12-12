package com.bobbyesp.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserApi
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SpotifyConnectDialog(onDismiss: () -> Unit, onConnected: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var browser by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    var cookie by remember { mutableStateOf("") }
    var signInJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    val validate: (String) -> Unit = { value ->
        scope.launch {
            busy = true
            failed = false
            status = "Checking your Spotify session…"
            val previous = SettingsStore.value.spDc
            SettingsStore.update { it.copy(spDc = value.trim()) }
            SpotifyUserSession.invalidate()
            val profile = runCatching {
                withContext(Dispatchers.IO) { SpotifyUserApi.profile() }
            }.getOrNull()
            busy = false
            if (profile != null) {
                onConnected()
            } else {
                SettingsStore.update { it.copy(spDc = previous) }
                SpotifyUserSession.invalidate()
                failed = true
                status = "That session did not work. Try signing in again."
            }
        }
    }

    val signIn: () -> Unit = {
        if (signInJob?.isActive != true) {
            manual = false
            failed = false
            status = "Opening your browser…"
            signInJob = scope.launch {
                busy = true
                val result = SpotifyBrowserLogin.signIn { name ->
                    browser = name
                    status = "Finish signing in the $name window. It closes when the session is saved."
                }
                busy = false
                if (result != null) {
                    validate(result)
                } else {
                    failed = true
                    status = if (browser == null) {
                        "No supported browser was found. Paste the sp_dc cookie instead."
                    } else {
                        "The browser closed before a Spotify session was found."
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) { signIn() }

    AlertDialog(
        onDismissRequest = {
            signInJob?.cancel()
            onDismiss()
        },
        title = { Text("Connect Spotify") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Sign in to Spotify in the browser window that opens. Spowlo uses a temporary " +
                        "profile that is deleted as soon as the session is saved.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (busy) {
                        TextButton(onClick = {
                            signInJob?.cancel()
                            busy = false
                            failed = true
                            status = "Sign-in cancelled."
                        }) {
                            Text("Cancel")
                        }
                    } else {
                        Button(onClick = signIn) { Text(if (failed) "Try again" else "Open browser") }
                    }
                    browser?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!manual) {
                    TextButton(onClick = { manual = true }) { Text("Paste the cookie manually") }
                } else {
                    OutlinedTextField(
                        value = cookie,
                        onValueChange = { cookie = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("sp_dc") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { validate(cookie) }),
                    )
                    Button(
                        onClick = { validate(cookie) },
                        enabled = !busy && cookie.isNotBlank(),
                    ) {
                        Text("Connect")
                    }
                }
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Waiting for sign-in to finish…",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                status?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = {
                    signInJob?.cancel()
                    onDismiss()
                },
            ) {
                Text("Close")
            }
        },
    )
}

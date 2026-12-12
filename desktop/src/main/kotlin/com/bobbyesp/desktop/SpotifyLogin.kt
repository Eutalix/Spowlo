package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.stringResource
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
    var status by remember { mutableStateOf<LoginStatus?>(null) }
    var failed by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    var cookie by remember { mutableStateOf("") }
    var signInJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    val validate: (String) -> Unit = { value ->
        scope.launch {
            busy = true
            failed = false
            status = LoginStatus.Checking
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
                status = LoginStatus.Failed
            }
        }
    }

    val signIn: () -> Unit = {
        if (signInJob?.isActive != true) {
            manual = false
            failed = false
            status = LoginStatus.OpeningBrowser
            signInJob = scope.launch {
                busy = true
                val result = SpotifyBrowserLogin.signIn(
                    forceOpen = SettingsStore.value.spDc.isNotBlank(),
                ) { name ->
                    browser = name
                    status = LoginStatus.BrowserWindow(name)
                }
                busy = false
                if (result != null) {
                    validate(result)
                } else {
                    failed = true
                    status = if (browser == null) LoginStatus.NoBrowser else LoginStatus.BrowserClosed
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
        title = { Text(stringResource(Res.string.sign_in_with_spotify)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(Res.string.spotify_connect_description),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (busy) {
                        TextButton(onClick = {
                            signInJob?.cancel()
                            busy = false
                            failed = true
                            status = LoginStatus.Cancelled
                        }) {
                            Text(stringResource(Res.string.cancel))
                        }
                    } else {
                        Button(onClick = signIn) {
                        Text(
                            if (failed) stringResource(Res.string.retry)
                            else stringResource(Res.string.open_browser)
                        )
                    }
                    }
                    browser?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!manual) {
                    TextButton(onClick = { manual = true }) { Text(stringResource(Res.string.paste_cookie_manually)) }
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
                        Text(stringResource(Res.string.sign_in_with_spotify))
                    }
                }
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(Res.string.waiting_for_sign_in),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                status?.let {
                    Text(
                        loginStatusText(it),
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
                Text(stringResource(Res.string.close))
            }
        },
    )
}

private sealed interface LoginStatus {
    data object Checking : LoginStatus
    data object Failed : LoginStatus
    data object OpeningBrowser : LoginStatus
    data class BrowserWindow(val name: String) : LoginStatus
    data object NoBrowser : LoginStatus
    data object BrowserClosed : LoginStatus
    data object Cancelled : LoginStatus
}

@Composable
private fun loginStatusText(status: LoginStatus): String = when (status) {
    LoginStatus.Checking -> stringResource(Res.string.checking_spotify_session)
    LoginStatus.Failed -> stringResource(Res.string.spotify_session_failed)
    LoginStatus.OpeningBrowser -> stringResource(Res.string.opening_browser)
    is LoginStatus.BrowserWindow -> stringResource(Res.string.finish_browser_sign_in, status.name)
    LoginStatus.NoBrowser -> stringResource(Res.string.no_supported_browser)
    LoginStatus.BrowserClosed -> stringResource(Res.string.browser_closed_before_session)
    LoginStatus.Cancelled -> stringResource(Res.string.sign_in_cancelled)
}

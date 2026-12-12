package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun YouTubeConnectDialog(
    forceOpen: Boolean,
    onDismiss: () -> Unit,
    onConnected: (YouTubeSignInResult) -> Unit,
) {
    var busy by remember { mutableStateOf(false) }
    var browser by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<YouTubeLoginStatus?>(null) }
    var failed by remember { mutableStateOf(false) }
    var signInJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    val signIn: () -> Unit = {
        if (signInJob?.isActive != true) {
            failed = false
            status = YouTubeLoginStatus.OpeningBrowser
            signInJob = scope.launch {
                busy = true
                val result = YouTubeCookies.signIn(forceOpen) { name ->
                    browser = name
                    status = YouTubeLoginStatus.BrowserWindow(name)
                }
                busy = false
                if (result != null) {
                    onConnected(result)
                } else {
                    failed = true
                    status = if (browser == null) {
                        YouTubeLoginStatus.NoBrowser
                    } else {
                        YouTubeLoginStatus.BrowserClosed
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
        title = { Text(stringResource(Res.string.sign_in_youtube)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(Res.string.use_cookies_desc),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (busy) {
                        TextButton(onClick = {
                            signInJob?.cancel()
                            busy = false
                            failed = true
                            status = YouTubeLoginStatus.Cancelled
                        }) {
                            Text(stringResource(Res.string.cancel))
                        }
                    } else {
                        Button(onClick = signIn) {
                            Text(
                                if (failed) stringResource(Res.string.retry)
                                else stringResource(Res.string.open_browser),
                            )
                        }
                    }
                    browser?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            Modifier.width(18.dp).height(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(Res.string.waiting_for_sign_in),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                status?.let {
                    Text(
                        youTubeLoginStatusText(it),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = {
                signInJob?.cancel()
                onDismiss()
            }) {
                Text(stringResource(Res.string.close))
            }
        },
    )
}

private sealed interface YouTubeLoginStatus {
    data object OpeningBrowser : YouTubeLoginStatus
    data class BrowserWindow(val name: String) : YouTubeLoginStatus
    data object NoBrowser : YouTubeLoginStatus
    data object BrowserClosed : YouTubeLoginStatus
    data object Cancelled : YouTubeLoginStatus
}

@Composable
private fun youTubeLoginStatusText(status: YouTubeLoginStatus): String = when (status) {
    YouTubeLoginStatus.OpeningBrowser -> stringResource(Res.string.opening_browser)
    is YouTubeLoginStatus.BrowserWindow ->
        stringResource(Res.string.finish_browser_sign_in, status.name)
    YouTubeLoginStatus.NoBrowser -> stringResource(Res.string.no_supported_browser)
    YouTubeLoginStatus.BrowserClosed -> stringResource(Res.string.browser_closed_before_session)
    YouTubeLoginStatus.Cancelled -> stringResource(Res.string.sign_in_cancelled)
}

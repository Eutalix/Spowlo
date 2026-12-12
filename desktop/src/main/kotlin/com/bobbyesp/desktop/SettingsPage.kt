package com.bobbyesp.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserSession
import javax.swing.JFileChooser

private val formats = listOf("mp3", "flac", "ogg", "opus", "m4a", "wav")
private val bitrates = listOf("auto", "128k", "160k", "192k", "256k", "320k")

@Composable
fun SettingsPage(status: SpotDLRuntime.Status, onSetup: () -> Unit) {
    val settings by SettingsStore.state.collectAsState()
    var showConnect by remember { mutableStateOf(false) }
    fun save(block: (Settings) -> Settings) = SettingsStore.update(block)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        Section("Output") {
            PathRow(
                label = "Download folder",
                value = settings.downloadDir,
                onChange = { path -> save { it.copy(downloadDir = path) } },
                directory = true,
            )
            DropdownRow("Format", settings.audioFormat, formats) { value ->
                save { it.copy(audioFormat = value) }
            }
            DropdownRow("Bitrate", settings.bitrate, bitrates) { value ->
                save { it.copy(bitrate = value) }
            }
            TextRow("File template", settings.outputFormat) { value ->
                save { it.copy(outputFormat = value) }
            }
            SwitchRow("Split by main artist", settings.splitByMainArtist) { value ->
                save { it.copy(splitByMainArtist = value) }
            }
        }

        Section("Download") {
            TextRow("Threads", settings.threads.toString()) { value ->
                value.toIntOrNull()?.let { count -> save { it.copy(threads = count.coerceIn(1, 16)) } }
            }
            TextRow("Proxy", settings.proxy) { value -> save { it.copy(proxy = value) } }
            PathRow(
                label = "yt-dlp cookies file",
                value = settings.cookiesFile,
                onChange = { path -> save { it.copy(cookiesFile = path) } },
            )
            SwitchRow("Retry without result filtering", settings.dontFilter) { value ->
                save { it.copy(dontFilter = value) }
            }
            SwitchRow("Download lyrics", settings.downloadLyrics) { value ->
                save { it.copy(downloadLyrics = value) }
            }
            SwitchRow("SponsorBlock", settings.sponsorBlock) { value ->
                save { it.copy(sponsorBlock = value) }
            }
            SwitchRow("Only verified results", settings.onlyVerifiedResults) { value ->
                save { it.copy(onlyVerifiedResults = value) }
            }
            SwitchRow("Skip explicit tracks", settings.skipExplicit) { value ->
                save { it.copy(skipExplicit = value) }
            }
            SwitchRow("Generate .lrc", settings.generateLrc) { value ->
                save { it.copy(generateLrc = value) }
            }
            SwitchRow("Skip album art", settings.skipAlbumArt) { value ->
                save { it.copy(skipAlbumArt = value) }
            }
            SwitchRow("Playlist numbering", settings.playlistNumbering) { value ->
                save { it.copy(playlistNumbering = value) }
            }
            SwitchRow("Notify on finish", settings.notifyOnFinish) { value ->
                save { it.copy(notifyOnFinish = value) }
            }
        }

        Section("Spotify account") {
            var cookie by remember(settings.spDc) { mutableStateOf(settings.spDc) }
            Text(
                "Sign in through your browser, or paste the sp_dc cookie below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { showConnect = true }) { Text("Connect Spotify") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = cookie,
                    onValueChange = { cookie = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("sp_dc") },
                    visualTransformation = PasswordVisualTransformation(),
                )
                Spacer(Modifier.width(10.dp))
                Button(onClick = {
                    save { it.copy(spDc = cookie.trim()) }
                    SpotifyUserSession.invalidate()
                }) {
                    Text("Save")
                }
            }
            Text(
                if (settings.spDc.isBlank()) "Not signed in" else "Cookie saved",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Section("Runtime") {
            Text(status.detail, style = MaterialTheme.typography.bodyMedium)
            if (status.python != null) {
                Text("Python: ${status.python}", style = MaterialTheme.typography.bodySmall)
            }
            if (status.ffmpeg != null) {
                Text("ffmpeg: ${status.ffmpeg}", style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onSetup) { Text("Run setup / update dependencies") }
            TextRow("Python path override", settings.pythonPath) { value ->
                save { it.copy(pythonPath = value.trim()) }
            }
            TextRow("ffmpeg path override", settings.ffmpegPath) { value ->
                save { it.copy(ffmpegPath = value.trim()) }
            }
        }
    }

    if (showConnect) {
        SpotifyConnectDialog(
            onDismiss = { showConnect = false },
            onConnected = { showConnect = false },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun TextRow(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(label) },
    )
}

@Composable
private fun PathRow(label: String, value: String, onChange: (String) -> Unit, directory: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.weight(1f),
            singleLine = true,
            label = { Text(label) },
        )
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = {
            val picked = pickPath(value, directory)
            if (picked != null) onChange(picked)
        }) { Text("Browse") }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun DropdownRow(label: String, value: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        androidx.compose.foundation.layout.Box {
            TextButton(onClick = { expanded = true }) { Text(value) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        },
                    )
                }
            }
        }
    }
}

private fun pickPath(initial: String, directory: Boolean): String? {
    val chooser = JFileChooser(initial.ifBlank { null }).apply {
        fileSelectionMode = if (directory) JFileChooser.DIRECTORIES_ONLY else JFileChooser.FILES_ONLY
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile?.absolutePath
    } else {
        null
    }

}

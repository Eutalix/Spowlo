package com.bobbyesp.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val formats = listOf("mp3", "flac", "ogg", "opus", "m4a", "wav")
private val bitrates = listOf("auto", "128k", "160k", "192k", "256k", "320k")
private val audioProviderOptions = listOf("YouTube", "YouTube Music", "Soundcloud", "Bandcamp", "Piped")
private val lyricProviderOptions = listOf("Synced", "Genius", "Musixmatch", "AZLyrics")
private val threadOptions = listOf("1", "2", "4", "6", "8", "12", "16")
private val themeOptions = listOf("System", "Light", "Dark")
private val updateFrequencies = listOf("Daily", "Weekly", "Monthly", "Disabled")

@Composable
fun SettingsPage(status: SpotDLRuntime.Status, updating: Boolean, onSetup: () -> Unit) {
    val settings by SettingsStore.state.collectAsState()
    var showConnect by remember { mutableStateOf(false) }
    var showSignOut by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun save(block: (Settings) -> Settings) = SettingsStore.update(block)

    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        SettingsSection("Spotify account") {
            SettingsRow(title = if (settings.spDc.isBlank()) "Not signed in" else "Signed in") {
                Button(onClick = { showConnect = true }) {
                    Text(if (settings.spDc.isBlank()) "Connect" else "Reconnect")
                }
            }
            var cookie by remember(settings.spDc) { mutableStateOf(settings.spDc) }
            SettingsTextField(
                label = "sp_dc cookie",
                value = cookie,
                onValueChange = { cookie = it },
                placeholder = "Paste the sp_dc cookie from open.spotify.com",
                masked = true,
                trailing = {
                    TextButton(
                        onClick = {
                            save { it.copy(spDc = cookie.trim()) }
                            SpotifyUserSession.invalidate()
                        },
                        enabled = cookie.trim() != settings.spDc,
                    ) { Text("Save") }
                },
            )
            if (settings.spDc.isNotBlank()) {
                SettingsRow(
                    title = "Sign out",
                    onClick = { showSignOut = true },
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Logout,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        SettingsSection("Appearance") {
            SettingsDropdownRow(
                title = "Theme",
                value = settings.themeMode.replaceFirstChar { it.uppercase() },
                options = themeOptions,
                onSelect = { value -> save { it.copy(themeMode = value.lowercase()) } },
            )
            SettingsSwitchRow(
                title = "Artwork colours",
                checked = settings.artworkColors,
                onChange = { value -> save { it.copy(artworkColors = value) } },
            )
        }

        SettingsSection("Downloads") {
            SettingsPathField(
                label = "Download folder",
                value = settings.downloadDir,
                onChange = { path -> save { it.copy(downloadDir = path) } },
                directory = true,
                extra = {
                    TextButton(onClick = { openFolder(settings.downloadDir) }) { Text("Open") }
                },
            )
            SettingsTextField(
                label = "File name template",
                value = settings.outputFormat,
                onValueChange = { value -> save { it.copy(outputFormat = value) } },
                placeholder = "{artists} - {title}.{output-ext}",
            )
            SettingsSwitchRow(
                title = "Split by main artist",
                checked = settings.splitByMainArtist,
                onChange = { value -> save { it.copy(splitByMainArtist = value) } },
            )
            SettingsSwitchRow(
                title = "Playlist numbering",
                checked = settings.playlistNumbering,
                onChange = { value -> save { it.copy(playlistNumbering = value) } },
            )
        }

        SettingsSection("Audio") {
            SettingsRow(title = "Providers") {}
            SettingsChips(
                options = audioProviderOptions,
                selected = settings.audioProviders,
                onToggle = { provider ->
                    save {
                        it.copy(
                            audioProviders = if (provider in it.audioProviders) {
                                it.audioProviders - provider
                            } else {
                                it.audioProviders + provider
                            }
                        )
                    }
                },
            )
            SettingsDropdownRow(
                title = "Audio format",
                value = settings.audioFormat,
                options = formats,
                onSelect = { value -> save { it.copy(audioFormat = value) } },
            )
            SettingsDropdownRow(
                title = "Audio quality",
                value = settings.bitrate,
                options = bitrates,
                onSelect = { value -> save { it.copy(bitrate = value) } },
            )
            SettingsSwitchRow(
                title = "SponsorBlock",
                checked = settings.sponsorBlock,
                onChange = { value -> save { it.copy(sponsorBlock = value) } },
            )
        }

        SettingsSection("Lyrics and metadata") {
            SettingsSwitchRow(
                title = "Download lyrics",
                checked = settings.downloadLyrics,
                onChange = { value -> save { it.copy(downloadLyrics = value) } },
            )
            if (settings.downloadLyrics) {
                SettingsRow(title = "Providers") {}
                SettingsChips(
                    options = lyricProviderOptions,
                    selected = settings.lyricProviders,
                    onToggle = { provider ->
                        save {
                            it.copy(
                                lyricProviders = if (provider in it.lyricProviders) {
                                    it.lyricProviders - provider
                                } else {
                                    it.lyricProviders + provider
                                }
                            )
                        }
                    },
                )
            }
            SettingsSwitchRow(
                title = "Generate .lrc",
                checked = settings.generateLrc,
                onChange = { value -> save { it.copy(generateLrc = value) } },
            )
            SettingsSwitchRow(
                title = "Skip album art",
                checked = settings.skipAlbumArt,
                onChange = { value -> save { it.copy(skipAlbumArt = value) } },
            )
        }

        SettingsSection("Matching") {
            SettingsSwitchRow(
                title = "Only verified results",
                checked = settings.onlyVerifiedResults,
                onChange = { value -> save { it.copy(onlyVerifiedResults = value) } },
            )
            SettingsSwitchRow(
                title = "Skip explicit tracks",
                checked = settings.skipExplicit,
                onChange = { value -> save { it.copy(skipExplicit = value) } },
            )
            SettingsSwitchRow(
                title = "Retry without filtering",
                checked = settings.dontFilter,
                onChange = { value -> save { it.copy(dontFilter = value) } },
            )
        }

        SettingsSection("Network and performance") {
            SettingsDropdownRow(
                title = "Threads",
                value = settings.threads.toString(),
                options = threadOptions,
                onSelect = { value -> value.toIntOrNull()?.let { count -> save { it.copy(threads = count) } } },
            )
            SettingsTextField(
                label = "Proxy",
                value = settings.proxy,
                onValueChange = { value -> save { it.copy(proxy = value) } },
                placeholder = "http://host:port",
            )
            SettingsPathField(
                label = "yt-dlp cookies file",
                value = settings.cookiesFile,
                onChange = { path -> save { it.copy(cookiesFile = path) } },
                directory = false,
            )
        }

        SettingsSection("Notifications") {
            SettingsSwitchRow(
                title = "Notify when a download finishes",
                checked = settings.notifyOnFinish,
                onChange = { value -> save { it.copy(notifyOnFinish = value) } },
            )
        }

        SettingsSection("Updates and runtime") {
            SettingsDropdownRow(
                title = "Dependency updates",
                value = settings.updateFrequency,
                options = updateFrequencies,
                onSelect = { value -> save { it.copy(updateFrequency = value) } },
            )
            SettingsRow(title = "Last check") {
                Text(
                    lastUpdateLabel(settings.lastDependencyUpdate),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingsRow(title = "Status") {
                Text(
                    status.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status.detail == "Ready") {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
            SettingsRow(
                title = "Update now",
                onClick = onSetup,
            ) {
                if (updating) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SettingsTextField(
                label = "Python path override",
                value = settings.pythonPath,
                onValueChange = { value -> save { it.copy(pythonPath = value.trim()) } },
            )
            SettingsTextField(
                label = "ffmpeg path override",
                value = settings.ffmpegPath,
                onValueChange = { value -> save { it.copy(ffmpegPath = value.trim()) } },
            )
        }

        SettingsSection("About") {
            val clipboard = LocalClipboardManager.current
            var copied by remember { mutableStateOf(false) }
            SettingsRow(
                title = "Version",
                onClick = {
                    scope.launch {
                        val report = withContext(Dispatchers.IO) { versionReport(status) }
                        clipboard.setText(AnnotatedString(report))
                        copied = true
                        delay(1600)
                        copied = false
                    }
                },
            ) {
                Text(
                    if (copied) "Copied" else BuildInfo.VERSION_NAME,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingsRow(
                title = "Project page",
                onClick = { openExternal("https://github.com/Eutalix/Spowlo") },
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingsRow(
                title = "spotDL",
                onClick = { openExternal("https://github.com/spotDL/spotify-downloader") },
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingsRow(
                title = "Application data",
                onClick = { openFolder(DesktopConfig.dataDir.absolutePath) },
            ) {
                Icon(
                    Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.padding(bottom = 24.dp))
    }
    ColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
    }

    if (showConnect) {
        SpotifyConnectDialog(
            onDismiss = { showConnect = false },
            onConnected = { showConnect = false },
        )
    }

    if (showSignOut) {
        ActionDialog(
            onDismissRequest = { showSignOut = false },
            icon = Icons.AutoMirrored.Outlined.Logout,
            title = "Sign out?",
            confirmText = "Sign out",
            onConfirm = {
                showSignOut = false
                save { it.copy(spDc = "") }
                scope.launch { SpotifyUserSession.signOut() }
                SpotifyUserSession.invalidate()
            },
        )
    }
}

private fun versionReport(status: SpotDLRuntime.Status): String = buildString {
    append("App version: ${BuildInfo.VERSION_NAME}\n")
    append(
        "OS: ${System.getProperty("os.name")} ${System.getProperty("os.version")} " +
            "(${System.getProperty("os.arch")})\n"
    )
    append("Java: ${System.getProperty("java.version")} (${System.getProperty("java.home")})\n")
    append("Python: ${commandVersion(status.python, "-V")}\n")
    append("ffmpeg: ${commandVersion(status.ffmpeg, "-version")}\n")
    append("Dependencies:\n")
    dependencyVersions(status.python).forEach { line -> append("  $line\n") }
}

private fun commandVersion(path: String?, arg: String): String {
    if (path == null) return "not found"
    val line = runCatching {
        val process = ProcessBuilder(path, arg).redirectErrorStream(true).start()
        process.inputStream.bufferedReader().use { it.readLine() }
    }.getOrNull() ?: return "$path (unknown version)"
    return "$line ($path)"
}

private fun dependencyVersions(python: String?): List<String> {
    if (python == null) return listOf("not installed")
    val output = runCatching {
        val process = ProcessBuilder(python, "-m", "pip", "freeze").redirectErrorStream(true).start()
        process.inputStream.bufferedReader().use { it.readText() }
    }.getOrNull()
    return output
        ?.lineSequence()
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.sorted()
        ?.toList()
        .orEmpty()
        .ifEmpty { listOf("not installed") }
}

private fun lastUpdateLabel(timestamp: Long): String =
    if (timestamp <= 0L) {
        "Not checked yet"
    } else {
        DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")
            .format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))
    }

private fun openFolder(path: String) {
    val dir = File(path)
    if (!dir.exists()) dir.mkdirs()
    openPath(dir.absolutePath)
}

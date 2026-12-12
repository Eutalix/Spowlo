package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.stringResource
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
        Text(stringResource(Res.string.settings), style = MaterialTheme.typography.headlineMedium)

        SettingsSection(stringResource(Res.string.section_account)) {
            SettingsRow(title = if (settings.spDc.isBlank()) stringResource(Res.string.not_signed_in)
                else stringResource(Res.string.signed_in)) {
                Button(onClick = { showConnect = true }) {
                    Text(
                        if (settings.spDc.isBlank()) stringResource(Res.string.sign_in_with_spotify)
                        else stringResource(Res.string.reconnect),
                    )
                }
            }
            var cookie by remember(settings.spDc) { mutableStateOf(settings.spDc) }
            SettingsTextField(
                label = stringResource(Res.string.sp_dc_cookie),
                value = cookie,
                onValueChange = { cookie = it },
                placeholder = stringResource(Res.string.sp_dc_cookie_hint),
                masked = true,
                trailing = {
                    TextButton(
                        onClick = {
                            save { it.copy(spDc = cookie.trim()) }
                            SpotifyUserSession.invalidate()
                        },
                        enabled = cookie.trim() != settings.spDc,
                    ) { Text(stringResource(Res.string.save)) }
                },
            )
            if (settings.spDc.isNotBlank()) {
                SettingsRow(
                    title = stringResource(Res.string.sign_out),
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

        SettingsSection(stringResource(Res.string.appearance)) {
            SettingsDropdownRow(
                title = stringResource(Res.string.theme),
                value = settings.themeMode,
                display = { themeLabel(it) },
                options = themeOptions,
                onSelect = { value -> save { it.copy(themeMode = value.lowercase()) } },
            )
            SettingsSwitchRow(
                title = stringResource(Res.string.metadata_artwork_colors),
                checked = settings.artworkColors,
                onChange = { value -> save { it.copy(artworkColors = value) } },
            )
        }

        SettingsSection(stringResource(Res.string.downloads)) {
            SettingsPathField(
                label = stringResource(Res.string.download_directory),
                value = settings.downloadDir,
                onChange = { path -> save { it.copy(downloadDir = path) } },
                directory = true,
                extra = {
                    TextButton(onClick = { openFolder(settings.downloadDir) }) {
                        Text(stringResource(Res.string.open))
                    }
                },
            )
            SettingsTextField(
                label = stringResource(Res.string.output_format),
                value = settings.outputFormat,
                onValueChange = { value -> save { it.copy(outputFormat = value) } },
                placeholder = "{artists} - {title}.{output-ext}",
            )
            SettingsSwitchRow(
                title = stringResource(Res.string.split_by_main_artist),
                checked = settings.splitByMainArtist,
                onChange = { value -> save { it.copy(splitByMainArtist = value) } },
            )
            SettingsSwitchRow(
                title = stringResource(Res.string.playlist_numbering),
                checked = settings.playlistNumbering,
                onChange = { value -> save { it.copy(playlistNumbering = value) } },
            )
        }

        SettingsSection(stringResource(Res.string.audio)) {
            SettingsRow(title = stringResource(Res.string.audio_provider)) {}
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
                title = stringResource(Res.string.audio_format),
                value = settings.audioFormat,
                options = formats,
                onSelect = { value -> save { it.copy(audioFormat = value) } },
            )
            SettingsDropdownRow(
                title = stringResource(Res.string.audio_quality),
                value = settings.bitrate,
                options = bitrates,
                onSelect = { value -> save { it.copy(bitrate = value) } },
            )
            SettingsSwitchRow(
                title = stringResource(Res.string.sponsorblock),
                checked = settings.sponsorBlock,
                onChange = { value -> save { it.copy(sponsorBlock = value) } },
            )
        }

        SettingsSection(stringResource(Res.string.section_metadata)) {
            SettingsSwitchRow(
                title = stringResource(Res.string.download_lyrics),
                checked = settings.downloadLyrics,
                onChange = { value -> save { it.copy(downloadLyrics = value) } },
            )
            if (settings.downloadLyrics) {
                SettingsRow(title = stringResource(Res.string.lyric_providers)) {}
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
                title = stringResource(Res.string.generate_lrc),
                checked = settings.generateLrc,
                onChange = { value -> save { it.copy(generateLrc = value) } },
            )
            SettingsSwitchRow(
                title = stringResource(Res.string.skip_album_art),
                checked = settings.skipAlbumArt,
                onChange = { value -> save { it.copy(skipAlbumArt = value) } },
            )
        }

        SettingsSection(stringResource(Res.string.section_matching)) {
            SettingsSwitchRow(
                title = stringResource(Res.string.only_verified_results),
                checked = settings.onlyVerifiedResults,
                onChange = { value -> save { it.copy(onlyVerifiedResults = value) } },
            )
            SettingsSwitchRow(
                title = stringResource(Res.string.skip_explict),
                checked = settings.skipExplicit,
                onChange = { value -> save { it.copy(skipExplicit = value) } },
            )
            SettingsSwitchRow(
                title = stringResource(Res.string.dont_filter_results),
                checked = settings.dontFilter,
                onChange = { value -> save { it.copy(dontFilter = value) } },
            )
        }

        SettingsSection(stringResource(Res.string.section_network_performance)) {
            SettingsDropdownRow(
                title = stringResource(Res.string.threads),
                value = settings.threads.toString(),
                options = threadOptions,
                onSelect = { value -> value.toIntOrNull()?.let { count -> save { it.copy(threads = count) } } },
            )
            SettingsTextField(
                label = stringResource(Res.string.proxy),
                value = settings.proxy,
                onValueChange = { value -> save { it.copy(proxy = value) } },
                placeholder = stringResource(Res.string.proxy_example),
            )
            SettingsPathField(
                label = stringResource(Res.string.cookies),
                value = settings.cookiesFile,
                onChange = { path -> save { it.copy(cookiesFile = path) } },
                directory = false,
            )
        }

        SettingsSection(stringResource(Res.string.section_notifications)) {
            SettingsSwitchRow(
                title = stringResource(Res.string.use_notifications),
                checked = settings.notifyOnFinish,
                onChange = { value -> save { it.copy(notifyOnFinish = value) } },
            )
        }

        SettingsSection(stringResource(Res.string.section_maintenance)) {
            SettingsDropdownRow(
                title = stringResource(Res.string.dependency_updates),
                value = settings.updateFrequency,
                display = { updateFrequencyLabel(it) },
                options = updateFrequencies,
                onSelect = { value -> save { it.copy(updateFrequency = value) } },
            )
            SettingsRow(title = stringResource(Res.string.last_check)) {
                Text(
                    lastUpdateLabel(settings.lastDependencyUpdate),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingsRow(title = stringResource(Res.string.status)) {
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
                title = stringResource(Res.string.update_now),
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
                label = stringResource(Res.string.python_path_override),
                value = settings.pythonPath,
                onValueChange = { value -> save { it.copy(pythonPath = value.trim()) } },
            )
            SettingsTextField(
                label = stringResource(Res.string.ffmpeg_path_override),
                value = settings.ffmpegPath,
                onValueChange = { value -> save { it.copy(ffmpegPath = value.trim()) } },
            )
        }

        SettingsSection(stringResource(Res.string.about)) {
            val clipboard = LocalClipboardManager.current
            var copied by remember { mutableStateOf(false) }
            SettingsRow(
                title = stringResource(Res.string.version),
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
                    if (copied) stringResource(Res.string.copied_to_clipboard) else BuildInfo.VERSION_NAME,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingsRow(
                title = stringResource(Res.string.project_page),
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
                title = stringResource(Res.string.application_data),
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
            title = stringResource(Res.string.sign_out_confirm_title),
            confirmText = stringResource(Res.string.sign_out),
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

@Composable
private fun themeLabel(value: String): String = when (value) {
    "light" -> stringResource(Res.string.theme_light)
    "dark" -> stringResource(Res.string.theme_dark)
    else -> stringResource(Res.string.theme_system)
}

@Composable
private fun updateFrequencyLabel(value: String): String = when (value) {
    "Weekly" -> stringResource(Res.string.update_weekly)
    "Monthly" -> stringResource(Res.string.update_monthly)
    "Disabled" -> stringResource(Res.string.update_disabled)
    else -> stringResource(Res.string.update_daily)
}

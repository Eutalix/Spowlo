package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserSession
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val formats = listOf("mp3", "flac", "ogg", "opus", "m4a", "wav")
private val bitrates = listOf("auto", "128k", "160k", "192k", "256k", "320k")
private val audioProviderOptions = listOf("YouTube", "YouTube Music", "Soundcloud", "Bandcamp", "Piped")
private val lyricProviderOptions = listOf("Synced", "Genius", "Musixmatch", "AZLyrics")
private val threadOptions = listOf("1", "2", "4", "6", "8", "12", "16")
private val themeOptions = listOf("system", "light", "dark")
private val updateFrequencies = listOf("Daily", "Weekly", "Monthly", "Disabled")
private val playlistTaggingOptions = listOf("off", "album", "album_cover")

private data class SettingsTab(
    val title: String,
    val icon: ImageVector,
    val content: @Composable () -> Unit,
)

@Composable
fun SettingsPage(
    status: SpotDLRuntime.Status,
    updating: Boolean,
    onSetup: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val settings by SettingsStore.state.collectAsState()
    var showConnect by remember { mutableStateOf(false) }
    var showSignOut by remember { mutableStateOf(false) }
    var showYoutubeConnect by remember { mutableStateOf(false) }
    var youtubeForceOpen by remember { mutableStateOf(false) }
    var showDeleteYoutube by remember { mutableStateOf(false) }
    var cookiesRevision by remember { mutableStateOf(0) }
    var showAccentColor by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    fun save(block: (Settings) -> Settings) = SettingsStore.update(block)

    LaunchedEffect(Unit) {
        if (
            settings.youtubeCookies &&
            settings.googleAccountEmail.isBlank() &&
            YouTubeCookies.hasProfile() &&
            YouTubeCookies.hasSavedCookies(settings.cookiesFile)
        ) {
            val email = YouTubeCookies.detectAccount()
            if (!email.isNullOrBlank()) {
                save { it.copy(googleAccountEmail = email) }
            }
        }
    }

    val isLight = when (settings.themeMode) {
        "light" -> true
        "dark" -> false
        else -> !isSystemInDarkTheme()
    }
    val youtubeSaved = remember(settings.cookiesFile, cookiesRevision) {
        YouTubeCookies.hasSavedCookies(settings.cookiesFile)
    }
    val playlistTagging = when {
        !settings.playlistNumbering -> "off"
        settings.playlistRetainTrackCover -> "album_cover"
        else -> "album"
    }

    val tabs = listOf(
        SettingsTab(stringResource(Res.string.general), Icons.Outlined.Tune) {
            SettingsSection(stringResource(Res.string.appearance)) {
                SettingsDropdownRow(
                    title = stringResource(Res.string.theme),
                    value = settings.themeMode,
                    display = { themeLabel(it) },
                    options = themeOptions,
                    onSelect = { value -> save { it.copy(themeMode = value.lowercase()) } },
                )
                SettingsRow(
                    title = stringResource(Res.string.accent_color),
                    description = stringResource(Res.string.accent_color_desc),
                    onClick = { showAccentColor = true },
                ) {
                    ThemeSwatch(
                        seedColor = settings.seedColor,
                        paletteStyle = settings.paletteStyle,
                        isLight = isLight,
                    )
                }
                SettingsSwitchRow(
                    title = stringResource(Res.string.metadata_artwork_colors),
                    checked = settings.artworkColors,
                    onChange = { value -> save { it.copy(artworkColors = value) } },
                )
            }
            SettingsSection(stringResource(Res.string.section_notifications)) {
                SettingsSwitchRow(
                    title = stringResource(Res.string.use_notifications),
                    checked = settings.notifyOnFinish,
                    onChange = { value -> save { it.copy(notifyOnFinish = value) } },
                )
            }
        },
        SettingsTab(stringResource(Res.string.downloads), Icons.Outlined.Download) {
            SettingsSection {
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
                    title = stringResource(Res.string.split_playlist),
                    description = stringResource(Res.string.split_playlist_desc),
                    checked = settings.splitByPlaylist,
                    onChange = { value -> save { it.copy(splitByPlaylist = value) } },
                )
                SettingsDropdownRow(
                    title = stringResource(Res.string.playlist_tagging),
                    value = playlistTagging,
                    options = playlistTaggingOptions,
                    display = { playlistTaggingLabel(it) },
                    onSelect = { value ->
                        save {
                            it.copy(
                                playlistNumbering = value != "off",
                                playlistRetainTrackCover = value == "album_cover",
                            )
                        }
                    },
                )
                SettingsSwitchRow(
                    title = stringResource(Res.string.incognito_mode),
                    description = stringResource(Res.string.incognito_mode_desc),
                    checked = settings.incognito,
                    onChange = { value -> save { it.copy(incognito = value) } },
                )
            }
        },
        SettingsTab(stringResource(Res.string.audio), Icons.Outlined.AudioFile) {
            SettingsSection {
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
                    enabled = !settings.preserveOriginalAudio,
                    onSelect = { value -> save { it.copy(bitrate = value) } },
                )
                SettingsSwitchRow(
                    title = stringResource(Res.string.preserve_original_audio),
                    checked = settings.preserveOriginalAudio,
                    onChange = { value -> save { it.copy(preserveOriginalAudio = value) } },
                )
                SettingsSwitchRow(
                    title = stringResource(Res.string.sponsorblock),
                    checked = settings.sponsorBlock,
                    onChange = { value -> save { it.copy(sponsorBlock = value) } },
                )
            }
        },
        SettingsTab(stringResource(Res.string.section_metadata), Icons.Outlined.Lyrics) {
            SettingsSection {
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
                SettingsSwitchRow(
                    title = stringResource(Res.string.use_yt_metadata),
                    description = stringResource(Res.string.use_yt_metadata_desc),
                    checked = settings.useYtMetadata,
                    onChange = { value -> save { it.copy(useYtMetadata = value) } },
                )
            }
        },
        SettingsTab(stringResource(Res.string.section_matching), Icons.Outlined.Checklist) {
            SettingsSection {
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
        },
        SettingsTab(stringResource(Res.string.accounts), Icons.Outlined.AccountCircle) {
            SettingsSection(stringResource(Res.string.cookies)) {
                SettingsSwitchRow(
                    title = stringResource(Res.string.use_cookies),
                    checked = settings.youtubeCookies,
                    onChange = { enabled ->
                        if (enabled && !youtubeSaved) {
                            youtubeForceOpen = false
                            showYoutubeConnect = true
                        } else {
                            save { it.copy(youtubeCookies = enabled) }
                        }
                    },
                )
                SettingsRow(
                    title = when {
                        settings.googleAccountEmail.isNotBlank() ->
                            stringResource(Res.string.signed_in_as, settings.googleAccountEmail)
                        youtubeSaved -> stringResource(Res.string.signed_in_youtube)
                        else -> stringResource(Res.string.sign_in_youtube)
                    },
                    onClick = {
                        youtubeForceOpen = true
                        showYoutubeConnect = true
                    },
                ) {
                    Icon(
                        Icons.Outlined.AccountCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SettingsRow(
                    title = stringResource(Res.string.clear_all_cookies),
                    onClick = if (youtubeSaved) {
                        { showDeleteYoutube = true }
                    } else {
                        null
                    },
                ) {
                    Icon(
                        Icons.Outlined.DeleteForever,
                        contentDescription = null,
                        tint = if (youtubeSaved) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        },
                    )
                }
                SettingsPathField(
                    label = stringResource(Res.string.cookies_file),
                    value = settings.cookiesFile,
                    onChange = { path ->
                        save { it.copy(cookiesFile = path, googleAccountEmail = "") }
                    },
                    directory = false,
                )
            }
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
        },
        SettingsTab(stringResource(Res.string.advanced), Icons.Outlined.Settings) {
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
            SettingsSection(stringResource(Res.string.app_name)) {
                SettingsRow(
                    title = stringResource(Res.string.about),
                    description = stringResource(Res.string.about_page),
                    onClick = onOpenAbout,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 860.dp) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                SettingsSidebar(tabs, selectedTab, { selectedTab = it }, Modifier.width(224.dp))
                SettingsContent(tabs[selectedTab], Modifier.weight(1f))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tabs.forEachIndexed { index, tab ->
                        FilterChip(
                            selected = index == selectedTab,
                            onClick = { selectedTab = index },
                            label = { Text(tab.title) },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                SettingsContent(tabs[selectedTab], Modifier.weight(1f))
            }
        }
    }

    if (showConnect) {
        SpotifyConnectDialog(
            onDismiss = { showConnect = false },
            onConnected = { showConnect = false },
        )
    }

    if (showYoutubeConnect) {
        YouTubeConnectDialog(
            forceOpen = youtubeForceOpen,
            onDismiss = { showYoutubeConnect = false },
            onConnected = { result ->
                showYoutubeConnect = false
                youtubeForceOpen = false
                cookiesRevision++
                save {
                    it.copy(
                        youtubeCookies = true,
                        cookiesFile = YouTubeCookies.file.absolutePath,
                        googleAccountEmail = result.email.orEmpty(),
                    )
                }
            },
        )
    }

    if (showAccentColor) {
        AccentColorDialog(
            seedColor = settings.seedColor,
            selectedStyle = settings.paletteStyle,
            isLight = isLight,
            onDismissRequest = { showAccentColor = false },
            onSelect = { argb, style ->
                save {
                    it.copy(
                        seedColor = argb.toLong() and 0xFFFFFFFFL,
                        paletteStyle = style,
                    )
                }
            },
        )
    }

    if (showDeleteYoutube) {
        ActionDialog(
            onDismissRequest = { showDeleteYoutube = false },
            icon = Icons.Outlined.DeleteForever,
            title = stringResource(Res.string.clear_all_cookies),
            supportingText = stringResource(Res.string.clear_all_cookies_desc),
            confirmText = stringResource(Res.string.delete),
            onConfirm = {
                showDeleteYoutube = false
                cookiesRevision++
                scope.launch { YouTubeCookies.clear() }
                save {
                    it.copy(
                        youtubeCookies = false,
                        googleAccountEmail = "",
                        cookiesFile = "",
                    )
                }
            },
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
                scope.launch {
                    SpotifyBrowserLogin.signOut()
                    SpotifyUserSession.signOut()
                }
                SpotifyUserSession.invalidate()
            },
        )
    }
}

@Composable
private fun SettingsSidebar(
    tabs: List<SettingsTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxHeight(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            tabs.forEachIndexed { index, tab ->
                val active = index == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                        )
                        .clickable { onSelect(index) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = if (active) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = tab.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (active) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsContent(tab: SettingsTab, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        Text(tab.title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(14.dp))
        val scroll = remember(tab.title) { ScrollState(0) }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                tab.content()
                Spacer(Modifier.height(24.dp))
            }
            ColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
        }
    }
}

private fun lastUpdateLabel(timestamp: Long): String =
    if (timestamp <= 0L) {
        "Not checked yet"
    } else {
        DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")
            .format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))
    }

internal fun openFolder(path: String) {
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
private fun playlistTaggingLabel(value: String): String = when (value) {
    "album" -> stringResource(Res.string.playlist_tagging_album)
    "album_cover" -> stringResource(Res.string.playlist_tagging_album_cover)
    else -> stringResource(Res.string.playlist_tagging_off)
}

@Composable
private fun updateFrequencyLabel(value: String): String = when (value) {
    "Weekly" -> stringResource(Res.string.update_weekly)
    "Monthly" -> stringResource(Res.string.update_monthly)
    "Disabled" -> stringResource(Res.string.update_disabled)
    else -> stringResource(Res.string.update_daily)
}

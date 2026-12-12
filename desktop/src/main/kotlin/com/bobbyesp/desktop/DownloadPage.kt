package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.bobbyesp.spowlo.utils.SpotifyLinkPreview
import com.bobbyesp.spowlo.utils.SpotifyMetadataFetcher
import com.bobbyesp.spowlo.utils.UrlValidator
import kotlinx.coroutines.delay
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor

private const val SPOTDL_URL = "https://github.com/spotDL/spotify-downloader"
private const val TELEGRAM_URL = "https://t.me/spowlo_chatroom"
private const val GITHUB_URL = "https://github.com/Eutalix/Spowlo"

@Composable
fun DownloadPage(
    runtimeReady: Boolean,
    search: SearchState,
    onEnqueue: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRedownload: (DownloadedSong) -> Unit,
    tasks: List<DownloadManager.Task>,
    songs: List<DownloadedSong>,
    onOpenQueue: () -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenTrack: (String) -> Unit,
) {
    var preview by remember { mutableStateOf<SpotifyLinkPreview?>(null) }
    var previewError by remember { mutableStateOf(false) }
    var clipboardLink by remember { mutableStateOf<UrlValidator.SpotifyLink?>(null) }
    val input = search.input
    val active = search.active
    val isLink = UrlValidator.isDownloadable(input)

    LaunchedEffect(Unit) {
        clipboardLink = readClipboardLink()
    }

    LaunchedEffect(input, active) {
        preview = null
        previewError = false
        if (active || !UrlValidator.isDownloadable(input)) return@LaunchedEffect
        delay(400)
        val result = SpotifyMetadataFetcher.fetchLinkPreview(UrlValidator.normalize(input))
        if (result == null) previewError = true else preview = result
    }

    val submit: () -> Unit = {
        val value = input.trim()
        when {
            value.isEmpty() -> Unit
            UrlValidator.isDownloadable(value) -> {
                onEnqueue(value)
                search.input = ""
                search.query = ""
            }

            else -> {
                search.query = value
                search.active = true
                search.reload++
            }
        }
    }

    val updateInput: (String) -> Unit = { value ->
        search.input = value
        if (search.active) {
            val term = value.trim()
            if (term.isEmpty() || UrlValidator.isDownloadable(term)) {
                search.active = false
                search.query = ""
            } else {
                search.query = term
            }
        }
    }

    val clear: () -> Unit = {
        search.input = ""
        search.query = ""
        search.active = false
        clipboardLink = readClipboardLink()
    }

    Column(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (active && event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                clear()
                true
            } else {
                false
            }
        },
    ) {
        if (!active) {
            HomeHeader()
        }

        HomeInput(
            value = input,
            onValueChange = updateInput,
            onSubmit = submit,
            onClear = clear,
            modifier = Modifier.padding(
                start = 24.dp,
                end = 24.dp,
                top = if (active) 18.dp else 4.dp,
                bottom = 10.dp,
            ),
        )

        if (active) {
            SearchContent(
                search = search,
                onOpenAlbum = onOpenAlbum,
                onOpenArtist = onOpenArtist,
                onOpenPlaylist = onOpenPlaylist,
                onOpenTrack = onOpenTrack,
                onDownload = onEnqueue,
                onRedownload = onRedownload,
                tasks = tasks,
                songs = songs,
                modifier = Modifier.weight(1f),
            )
        } else {
            HomeContent(
                preview = preview,
                previewError = previewError,
                clipboardLink = clipboardLink,
                onUseClipboard = { link ->
                    clipboardLink = null
                    search.input = "https://open.spotify.com/${link.type}/${link.id}"
                },
                onOpenPreview = {
                    if (UrlValidator.parseSpotifyLink(input) != null) onOpenLink(input)
                },
                tasks = tasks,
                songs = songs,
                onCancel = onCancel,
                onOpenQueue = onOpenQueue,
                onOpenLink = onOpenLink,
                modifier = Modifier.weight(1f),
            )
        }

        if (!active) {
            CommunityFooter()
        }
    }
}

@Composable
private fun HomeHeader() {
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, top = 20.dp, end = 24.dp, bottom = 8.dp)) {
        Text(stringResource(Res.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Row {
            Text(
                stringResource(Res.string.home_tagline) + " ",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "spotDL",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { openExternal(SPOTDL_URL) }
                    .padding(horizontal = 1.dp),
            )
        }
    }
}

@Composable
private fun HomeInput(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLink = UrlValidator.isDownloadable(value)
    Surface(
        modifier = modifier.fillMaxWidth().height(56.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isLink) Icons.Outlined.Link else Icons.Outlined.Search,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f).onPreviewKeyEvent { event ->
                    if (event.key != Key.Enter && event.key != Key.NumPadEnter) {
                        return@onPreviewKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) onSubmit()
                    true
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = if (isLink) ImeAction.Done else ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { onSubmit() },
                    onSearch = { onSubmit() },
                ),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                                stringResource(Res.string.home_input_hint) +
                                    " (you can also drag and drop a link heh)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (value.isNotEmpty()) {
                IconButton(onClick = onClear, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Filled.Clear,
                        contentDescription = stringResource(Res.string.clear),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (value.isNotBlank()) {
                InputActionChip(isLink = isLink, onClick = onSubmit)
            }
        }
    }
}

@Composable
private fun InputActionChip(isLink: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.height(38.dp),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isLink) Icons.Outlined.FileDownload else Icons.Outlined.Search,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (isLink) stringResource(Res.string.download) else stringResource(Res.string.searcher),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun HomeContent(
    preview: SpotifyLinkPreview?,
    previewError: Boolean,
    clipboardLink: UrlValidator.SpotifyLink?,
    onUseClipboard: (UrlValidator.SpotifyLink) -> Unit,
    onOpenPreview: () -> Unit,
    tasks: List<DownloadManager.Task>,
    songs: List<DownloadedSong>,
    onCancel: (String) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val running = tasks.filter {
        it.status == DownloadManager.Status.QUEUED ||
            it.status == DownloadManager.Status.FETCHING ||
            it.status == DownloadManager.Status.DOWNLOADING
    }
    val recent = songs.take(4)

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        clipboardLink?.let { link ->
            item {
                PasteSuggestion(onClick = { onUseClipboard(link) })
            }
        }

        if (preview != null) {
            item {
                PreviewCard(preview = preview, onClick = onOpenPreview)
            }
        }

        if (previewError) {
            item {
                Text(
                    stringResource(Res.string.home_preview_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
        }

        if (running.isNotEmpty()) {
            item { HomeSectionHeader(stringResource(Res.string.downloading)) }
            items(running.takeLast(3), key = { "task-${it.id}" }) { task ->
                RunningTaskRow(
                    task = task,
                    onCancel = { onCancel(task.id) },
                    onOpen = {
                        if (UrlValidator.parseSpotifyLink(task.url) != null) onOpenLink(task.url) else onOpenQueue()
                    },
                )
            }
        }

        if (recent.isNotEmpty()) {
            item {
                HomeSectionHeader(
                    title = stringResource(Res.string.home_recent),
                    action = stringResource(Res.string.see_all),
                    onAction = onOpenQueue,
                )
            }
            items(recent, key = { "song-${it.id}" }) { song ->
                RecentSongRow(
                    song = song,
                    onOpen = {
                        if (UrlValidator.parseSpotifyLink(song.songUrl) != null) onOpenLink(song.songUrl) else onOpenQueue()
                    },
                )
            }
        } else if (running.isEmpty()) {
            item {
                Text(
                    stringResource(Res.string.url_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                )
            }
        }
    }
}

@Composable
private fun PasteSuggestion(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(start = 16.dp, top = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.ContentPaste,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(Res.string.home_paste_link),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun PreviewCard(preview: SpotifyLinkPreview, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (preview.artworkUrl.isNotBlank()) {
            AsyncImage(
                model = preview.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp).clip(MaterialTheme.shapes.small),
            )
        } else {
            Box(
                Modifier.size(52.dp).clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                preview.name,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                preview.subtitle.ifBlank { preview.type.replaceFirstChar { it.uppercase() } },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val trailing = when {
            preview.durationMs > 0 -> formatDuration(preview.durationMs.toInt())
            preview.songCount > 0 -> pluralStringResource(Res.plurals.song_count, preview.songCount, preview.songCount)
            else -> ""
        }
        if (trailing.isNotBlank()) {
            Text(
                trailing,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(18.dp).padding(start = 4.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun RunningTaskRow(
    task: DownloadManager.Task,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = task.artworkUrl, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                task.title,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when (task.status) {
                    DownloadManager.Status.QUEUED -> stringResource(Res.string.queued)
                    DownloadManager.Status.FETCHING -> stringResource(Res.string.fetching_metadata)
                    else -> task.subtitle.ifBlank { task.console.lineSequence().lastOrNull().orEmpty() }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        if (task.status == DownloadManager.Status.DOWNLOADING && task.progress > 0f) {
            LinearProgressIndicator(
                progress = { task.progress.coerceIn(0f, 1f) },
                modifier = Modifier.width(140.dp),
            )
        } else {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        IconButton(onClick = onCancel, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Filled.Clear,
                contentDescription = stringResource(Res.string.cancel),
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecentSongRow(song: DownloadedSong, onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = song.thumbnailUrl, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.songName,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.songAuthor.ifBlank { stringResource(Res.string.unknown_artist) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (song.songDuration > 0) {
            Text(
                formatDuration((song.songDuration * 1000).toInt()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CommunityFooter() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CommunityButton(stringResource(Res.string.telegram), TELEGRAM_URL, Modifier.weight(1f))
        CommunityButton(stringResource(Res.string.github), GITHUB_URL, Modifier.weight(1f))
    }
}

@Composable
private fun CommunityButton(label: String, url: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.heightIn(min = 40.dp),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        onClick = { openExternal(url) },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun readClipboardLink(): UrlValidator.SpotifyLink? = runCatching {
    val text = Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
    text?.let { UrlValidator.parseSpotifyLink(it) }
}.getOrNull()

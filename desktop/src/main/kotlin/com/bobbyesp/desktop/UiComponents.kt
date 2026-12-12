package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.rememberCursorPositionProvider
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

fun formatDuration(ms: Int): String {
    if (ms <= 0) return ""
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (minutes >= 60) {
        val hours = minutes / 60
        "%d:%02d:%02d".format(hours, minutes % 60, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

@Composable
fun formatCollectionDuration(ms: Long): String {
    if (ms <= 0) return ""
    val minutes = ms / 60_000
    val hours = minutes / 60
    val remaining = minutes % 60
    return when {
        hours > 0 && remaining > 0 -> stringResource(Res.string.duration_hours_minutes, hours, remaining)
        hours > 0 -> stringResource(Res.string.duration_hours, hours)
        else -> stringResource(Res.string.duration_minutes, minutes)
    }
}

fun formatCount(count: Int): String = when {
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000f)
    count >= 10_000 -> "%.0fK".format(count / 1_000f)
    count >= 1_000 -> "%.1fK".format(count / 1_000f)
    else -> count.toString()
}

fun spotifyTrackUrl(id: String): String = "https://open.spotify.com/track/$id"

fun spotifyAlbumUrl(id: String): String = "https://open.spotify.com/album/$id"

fun spotifyPlaylistUrl(id: String): String = "https://open.spotify.com/playlist/$id"

@Composable
fun Artwork(
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
) {
    Box(
        modifier = modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNullOrBlank()) {
            Icon(
                Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(28.dp),
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun ArtworkBackdrop(url: String?, modifier: Modifier = Modifier) {
    val surface = MaterialTheme.colorScheme.surface
    Box(modifier) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.3f
                        scaleY = 1.3f
                    }
                    .blur(72.dp),
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to surface.copy(alpha = 0.2f),
                        0.32f to surface.copy(alpha = 0.5f),
                        0.56f to surface.copy(alpha = 0.88f),
                        0.72f to surface,
                        1f to surface,
                    )
                )
        )
    }
}

@Composable
fun ColorBackdrop(color: Color, modifier: Modifier = Modifier) {
    val surface = MaterialTheme.colorScheme.surface
    Box(
        modifier.background(
            Brush.verticalGradient(
                0f to color.copy(alpha = 0.5f),
                0.4f to lerp(color, surface, 0.55f).copy(alpha = 0.75f),
                0.66f to surface,
                1f to surface,
            )
        )
    )
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.weight(1f))
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun TrackRow(
    title: String,
    artists: String,
    modifier: Modifier = Modifier,
    trackNumber: String? = null,
    durationMs: Int? = null,
    explicit: Boolean = false,
    artworkUrl: String? = null,
    download: DownloadManager.Task? = null,
    downloaded: DownloadedSong? = null,
    spotifyUrl: String? = null,
    onRedownload: ((DownloadedSong) -> Unit)? = null,
    onOpen: () -> Unit,
    onDownload: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background by animateColorAsState(
        if (hovered) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f) else Color.Transparent,
        label = "trackHover",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(MaterialTheme.shapes.medium)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .background(background)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (trackNumber != null) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = trackNumber,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        if (artworkUrl != null) {
            Artwork(
                url = artworkUrl,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.size(44.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(
            modifier = Modifier.weight(1f).padding(
                start = if (trackNumber != null || artworkUrl != null) 10.dp else 0.dp,
                end = 6.dp,
            ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (explicit) {
                    Spacer(Modifier.width(6.dp))
                    ExplicitBadge()
                }
            }
            if (artists.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = artists,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (durationMs != null) {
            Text(
                text = formatDuration(durationMs),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp, end = 6.dp),
            )
        }
        val saved = downloaded?.takeIf { it.exists() }
        when {
            saved != null -> DownloadedTrackAction(saved, onRedownload)
            onDownload != null -> DownloadAction(download = download, onClick = onDownload)
        }
        if (spotifyUrl != null) {
            TrackRowMenu(spotifyUrl)
        }
    }
}

@Composable
private fun DownloadedTrackAction(
    song: DownloadedSong,
    onRedownload: ((DownloadedSong) -> Unit)?,
) {
    var confirm by remember { mutableStateOf(false) }
    IconButton(onClick = { if (onRedownload != null) confirm = true }) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = stringResource(Res.string.downloaded),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
    if (confirm) {
        ActionDialog(
            onDismissRequest = { confirm = false },
            icon = Icons.Outlined.Refresh,
            title = stringResource(Res.string.redownload_named_title, song.songName),
            supportingText = stringResource(Res.string.redownload_replace_file),
            confirmText = stringResource(Res.string.redownload),
            onConfirm = {
                confirm = false
                onRedownload?.invoke(song)
            },
        )
    }
}

@Composable
private fun TrackRowMenu(spotifyUrl: String) {
    val clipboard = LocalClipboardManager.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                Icons.Outlined.MoreVert,
                contentDescription = stringResource(Res.string.more_options),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DesktopMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.open_in_spotify)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
                onClick = {
                    expanded = false
                    openExternal(spotifyUrl)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.copy_link)) },
                leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                onClick = {
                    expanded = false
                    clipboard.setText(AnnotatedString(spotifyUrl))
                },
            )
        }
    }
}

@Composable
fun DownloadAction(download: DownloadManager.Task?, onClick: () -> Unit) {
    when (download?.status) {
        DownloadManager.Status.QUEUED,
        DownloadManager.Status.FETCHING,
        -> Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }

        DownloadManager.Status.DOWNLOADING -> Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { download.progress.coerceIn(0f, 1f) },
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
            )
        }

        DownloadManager.Status.DONE -> Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = stringResource(Res.string.downloaded),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }

        else -> IconButton(onClick = onClick) {
            Icon(Icons.Outlined.Download, contentDescription = stringResource(Res.string.download))
        }
    }
}

@Composable
fun ExplicitBadge() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    ) {
        Text(
            text = "E",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun CollectionRow(
    imageUrl: String?,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    circular: Boolean = false,
    trailing: String? = null,
    trailingContent: @Composable (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background by animateColorAsState(
        if (hovered) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f) else Color.Transparent,
        label = "rowHover",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .background(background)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            url = imageUrl,
            shape = if (circular) CircleShape else RoundedCornerShape(8.dp),
            modifier = Modifier.size(52.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingContent != null) {
            trailingContent()
        } else if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun ErrorState(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
            }
        }
    }
}

@Composable
fun EmptyState(message: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun PageTitle(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun MonoText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
    )
}

@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    ) {
        Box(content = content)
    }
}

@Composable
fun m3ScrollbarStyle(): ScrollbarStyle {
    val onSurface = MaterialTheme.colorScheme.onSurface
    return remember(onSurface) {
        ScrollbarStyle(
            minimalHeight = 32.dp,
            thickness = 8.dp,
            shape = CircleShape,
            hoverDurationMillis = 160,
            unhoverColor = onSurface.copy(alpha = 0.32f),
            hoverColor = onSurface.copy(alpha = 0.62f),
        )
    }
}

@Composable
fun ListScrollbar(
    state: LazyListState,
    modifier: Modifier = Modifier,
) {
    val scrollable by remember {
        derivedStateOf { state.canScrollForward || state.canScrollBackward }
    }
    if (scrollable) {
        CompositionLocalProvider(LocalScrollbarStyle provides m3ScrollbarStyle()) {
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(state),
                modifier = modifier.fillMaxHeight().padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
fun ColumnScrollbar(
    state: androidx.compose.foundation.ScrollState,
    modifier: Modifier = Modifier,
) {
    val scrollable by remember { derivedStateOf { state.maxValue > 0 } }
    if (scrollable) {
        CompositionLocalProvider(LocalScrollbarStyle provides m3ScrollbarStyle()) {
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(state),
                modifier = modifier.fillMaxHeight().padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
fun ShelfRow(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    spacedBy: Dp = 12.dp,
    content: LazyListScope.() -> Unit,
) {
    val state = rememberLazyListState()
    val scrollable by remember {
        derivedStateOf { state.canScrollForward || state.canScrollBackward }
    }
    Column(modifier.fillMaxWidth()) {
        LazyRow(
            state = state,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(spacedBy),
            content = content,
        )
        if (scrollable) {
            CompositionLocalProvider(LocalScrollbarStyle provides m3ScrollbarStyle()) {
                HorizontalScrollbar(
                    adapter = rememberScrollbarAdapter(state),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 6.dp),
                )
            }
        }
    }
}

// Desktop menus open at the pointer: popups anchored inside lazy items land at the window corner.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DesktopMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return
    val positionProvider = rememberCursorPositionProvider(
        offset = DpOffset(0.dp, 4.dp),
        alignment = Alignment.TopEnd,
        windowMargin = 8.dp,
    )
    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 180.dp, max = 320.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
                    content = content,
                )
            }
        }
    }
}

fun openExternal(url: String) {
    openPath(url)
}

fun openPath(target: String) {
    if (target.isBlank()) return
    if (DesktopConfig.isWindows) {
        val opened = runCatching {
            ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", target).start()
        }.isSuccess
        if (opened) return
    } else {
        val launchers = listOf(listOf("xdg-open", target), listOf("gio", "open", target))
        for (launcher in launchers) {
            if (onPath(launcher.first()) && runCatching { ProcessBuilder(launcher).start() }.isSuccess) return
        }
    }
    runCatching {
        if (java.awt.Desktop.isDesktopSupported()) {
            val desktop = java.awt.Desktop.getDesktop()
            val file = java.io.File(target)
            if (file.exists()) desktop.open(file) else desktop.browse(java.net.URI(target))
        }
    }
}

private fun onPath(name: String): Boolean =
    System.getenv("PATH").orEmpty()
        .split(java.io.File.pathSeparator)
        .any { java.io.File(it, name).canExecute() }

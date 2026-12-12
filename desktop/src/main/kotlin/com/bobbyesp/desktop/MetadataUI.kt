package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlin.math.roundToInt

private const val BACKDROP_FADE_PX = 640f

/**
 * Page frame shared by album, playlist, artist, track and liked-songs screens: blurred artwork,
 * a bar that fades into the surface while scrolling, and the artwork-derived accent colours.
 */
@Composable
fun MetadataScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    artworkUrl: String? = null,
    spotifyUrl: String = "",
    seed: Color? = null,
    backdrop: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable (LazyListState) -> Unit,
) {
    val listState = rememberLazyListState()
    val scrolled by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / BACKDROP_FADE_PX).coerceIn(0f, 1f)
            }
        }
    }
    val surface = MaterialTheme.colorScheme.surface
    val barColor = lerp(Color.Transparent, surface, scrolled)
    val barAlpha by animateFloatAsState(scrolled, label = "barTitle")
    val settings by SettingsStore.state.collectAsState()

    ArtworkColorTheme(if (settings.artworkColors) seed else null) {
        Box(modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - scrolled }) {
                if (backdrop != null) backdrop() else ArtworkBackdrop(artworkUrl)
            }
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .background(barColor)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).graphicsLayer { alpha = barAlpha },
                    )
                    if (spotifyUrl.isNotBlank()) {
                        MetadataOverflowMenu(spotifyUrl)
                    }
                }
                Box(Modifier.weight(1f)) {
                    content(listState)
                    ListScrollbar(listState, Modifier.align(Alignment.CenterEnd))
                }
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun rememberArtworkSize(): Dp {
    val window = LocalWindowInfo.current
    val density = LocalDensity.current
    val widthDp = with(density) { window.containerSize.width.toDp() }
    return (widthDp * 0.52f).coerceIn(168.dp, 212.dp)
}

@Composable
fun CollectionArtwork(
    url: String,
    scrollState: LazyListState? = null,
    shape: Shape = RoundedCornerShape(20.dp),
) {
    val size = rememberArtworkSize()
    val sizePx = with(LocalDensity.current) { size.toPx() }
    Box(
        modifier = Modifier
            .size(size)
            .shadow(
                elevation = 18.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.5f),
                spotColor = Color.Black.copy(alpha = 0.5f),
            )
            .clip(shape),
    ) {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val offset = if (scrollState != null && scrollState.firstVisibleItemIndex == 0) {
                        scrollState.firstVisibleItemScrollOffset
                    } else {
                        0
                    }
                    val progress = (offset / (sizePx * 0.8f)).coerceIn(0f, 1f)
                    translationY = -sizePx * 0.05f * progress
                    scaleX = 1f + 0.12f * progress
                    scaleY = 1f + 0.12f * progress
                },
        )
    }
}

@Composable
fun MetadataHero(
    title: String,
    modifier: Modifier = Modifier,
    artworkUrl: String? = null,
    artworkShape: Shape = RoundedCornerShape(20.dp),
    scrollState: LazyListState? = null,
    artwork: (@Composable BoxScope.() -> Unit)? = null,
    details: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                artwork != null -> Box(Modifier.size(rememberArtworkSize()), contentAlignment = Alignment.Center) {
                    artwork()
                }

                !artworkUrl.isNullOrBlank() -> CollectionArtwork(artworkUrl, scrollState, artworkShape)
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = HeroTitleStyle,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            details()
        }
    }
}

@Composable
fun MetadataMetaLine(vararg parts: String, modifier: Modifier = Modifier) {
    val visible = parts.filter { it.isNotBlank() }
    if (visible.isEmpty()) return
    Text(
        text = visible.joinToString("  ·  "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = 0.2.sp,
        modifier = modifier,
    )
}

@Composable
fun MetadataArtistLine(
    artists: List<com.adamratzman.spotify.models.SimpleArtist>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        artists.forEachIndexed { index, artist ->
            Text(
                text = artist.name + if (index == artists.lastIndex) "" else ",",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onOpen(artist.id) }
                    .padding(horizontal = 2.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
fun MetadataOwnerLine(name: String, imageUrl: String = "", modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (imageUrl.isNotBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Outlined.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun MetadataSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = 1.6.sp,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 8.dp),
    )
}

@Composable
fun MetadataDetailCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    ) {
        Column(content = content)
    }
}

@Composable
fun MetadataDetailRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.6f),
        )
        if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp).size(18.dp),
            )
        }
    }
}

@Composable
fun MetadataOverflowMenu(spotifyUrl: String) {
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
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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

/** Confirmation shown before enqueueing a large collection. */
@Composable
fun DownloadManyDialog(
    count: Int,
    durationMs: Long,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val bytes = remember(durationMs) { estimateDownloadBytes(durationMs) }
    ActionDialog(
        onDismissRequest = onDismiss,
        icon = Icons.Outlined.Download,
        title = stringResource(Res.string.download_missing_confirm_title, count),
        supportingText = if (bytes > 0) stringResource(Res.string.download_estimate_only, formatBytes(bytes)) else "",
        confirmText = stringResource(Res.string.download),
        onConfirm = onConfirm,
    )
}

/** Wide button under the hero plus the rough size estimate, matching the Android download row. */
@Composable
fun CollectionDownloadActions(
    label: String,
    url: String,
    durationMs: Long,
    tasks: List<DownloadManager.Task>,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
    downloadKey: String = url,
    onCancel: (() -> Unit)? = null,
    allDownloaded: Boolean = false,
    preparing: Boolean = false,
) {
    val task = tasks.lastOrNull {
        it.url == downloadKey && it.status != DownloadManager.Status.CANCELED
    }
    val active = task?.status == DownloadManager.Status.QUEUED ||
        task?.status == DownloadManager.Status.FETCHING ||
        task?.status == DownloadManager.Status.DOWNLOADING
    val estimate = remember(durationMs) { estimateDownloadBytes(durationMs) }
    val free = remember(durationMs) { freeDiskBytes() }
    val needsSpace = !allDownloaded && estimate > 0 && free > 0 && estimate > free
    var confirmSpace by remember { mutableStateOf(false) }

    val start: () -> Unit = {
        if (needsSpace) confirmSpace = true else onDownload()
    }

    Column(modifier) {
        if (allDownloaded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(stringResource(Res.string.all_downloaded), style = MaterialTheme.typography.labelLarge)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = start,
                    enabled = !active && !preparing,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) {
                    when {
                        preparing -> {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(Res.string.preparing))
                        }

                        task?.status == DownloadManager.Status.DONE -> {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(label)
                        }

                        active -> {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                when (task?.status) {
                                    DownloadManager.Status.QUEUED -> stringResource(Res.string.queued)
                                    DownloadManager.Status.FETCHING -> stringResource(Res.string.fetching_metadata)
                                    else -> {
                                        val percent = ((task?.progress ?: 0f) * 100).roundToInt()
                                        if (percent > 0) stringResource(Res.string.downloading_percent, "$percent%")
                                        else stringResource(Res.string.downloading)
                                    }
                                }
                            )
                        }

                        else -> {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (task?.status == DownloadManager.Status.ERROR) stringResource(Res.string.retry)
                                else label,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                if (active && onCancel != null) {
                    Spacer(Modifier.width(10.dp))
                    TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) }
                }
            }
        }
        if (task?.status == DownloadManager.Status.ERROR && task.error.isNotBlank()) {
            Text(
                text = task.error.lineSequence().firstOrNull().orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (estimate > 0 && !allDownloaded) {
            Text(
                text = if (free > 0) {
                    stringResource(
                        Res.string.download_estimate,
                        formatBytes(estimate),
                        formatBytes(free),
                    )
                } else {
                    stringResource(Res.string.download_estimate_only, formatBytes(estimate))
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (needsSpace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }

    if (confirmSpace) {
        ActionDialog(
            onDismissRequest = { confirmSpace = false },
            icon = Icons.Outlined.Download,
            title = stringResource(Res.string.not_enough_space_title),
            supportingText = stringResource(
                Res.string.not_enough_space_message,
                formatBytes(estimate),
                formatBytes(free),
            ),
            confirmText = stringResource(Res.string.download_anyway),
            onConfirm = {
                confirmSpace = false
                onDownload()
            },
        )
    }
}

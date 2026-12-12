package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserApi
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.UserTrack
import com.bobbyesp.spowlo.utils.toSpotifySong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LikedHeroBrush = Brush.linearGradient(listOf(Color(0xFF7C5CFF), Color(0xFF4A1FD6)))
private val LikedSongsColor = Color(0xFF450AF5)

@Composable
fun LikedSongsPage(
    onBack: () -> Unit,
    onOpenTrack: (String) -> Unit,
    onDownload: (String) -> Unit,
    onDownloadSongs: (String, List<com.bobbyesp.library.domain.model.SpotifySong>, String) -> Unit,
    onRedownload: (DownloadedSong) -> Unit,
    tasks: List<DownloadManager.Task>,
    songs: List<DownloadedSong>,
) {
    val tracks = remember { mutableStateListOf<UserTrack>() }
    var total by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val likedSongsError = desktopString(Res.string.liked_songs_error)
    val likedSongsErrorMore = desktopString(Res.string.liked_songs_error_more)

    LaunchedEffect(reload) {
        loading = true
        error = null
        tracks.clear()
        runCatching {
            withContext(Dispatchers.IO) { SpotifyUserApi.likedTracks(0) }
        }.onSuccess { page ->
            tracks.addAll(page.tracks)
            total = page.total
        }.onFailure {
            error = it.message ?: likedSongsError
        }
        loading = false
    }

    val loadMore: () -> Unit = {
        if (!loadingMore && tracks.size < total) {
            loadingMore = true
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { SpotifyUserApi.likedTracks(tracks.size) }
                }.onSuccess { page ->
                    val known = tracks.mapTo(HashSet()) { it.id }
                    tracks.addAll(page.tracks.filterNot { it.id in known })
                    total = page.total
                }.onFailure {
                    error = it.message ?: likedSongsErrorMore
                }
                loadingMore = false
            }
        }
    }

    val totalDurationMs = tracks.sumOf { it.durationMs }

    MetadataScreen(
        title = stringResource(Res.string.liked_songs),
        onBack = onBack,
        seed = LikedSongsColor,
        backdrop = { ColorBackdrop(LikedSongsColor, Modifier.fillMaxSize()) },
    ) { listState ->
        when {
            loading -> LoadingState()
            error != null -> ErrorState(error!!, onRetry = { reload++ })
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 32.dp),
            ) {
                item {
                    MetadataHero(
                        title = stringResource(Res.string.liked_songs),
                        scrollState = listState,
                        artwork = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .shadow(
                                        elevation = 18.dp,
                                        shape = RoundedCornerShape(20.dp),
                                        clip = false,
                                        ambientColor = Color.Black.copy(alpha = 0.5f),
                                        spotColor = Color.Black.copy(alpha = 0.5f),
                                    )
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(LikedHeroBrush),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.Favorite,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(56.dp),
                                )
                            }
                        },
                    ) {
                        MetadataMetaLine(
                            pluralStringResource(Res.plurals.song_count, total, total),
                            formatCollectionDuration(totalDurationMs),
                        )
                    }
                }
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        val missing = tracks.filter { songs.findDownloaded(it.url) == null }
                        val allDownloaded = tracks.isNotEmpty() && missing.isEmpty()
                        val likedSongsTitle = stringResource(Res.string.liked_songs)
                        Button(
                            onClick = {
                                onDownloadSongs(
                                    likedSongsTitle,
                                    missing.map { it.toSpotifySong() },
                                    "spotify:liked#missing",
                                )
                            },
                            enabled = missing.isNotEmpty(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) {
                            Icon(
                                when {
                                    allDownloaded -> Icons.Filled.CheckCircle
                                    else -> Icons.Outlined.Download
                                },
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                when {
                                    allDownloaded -> stringResource(Res.string.all_downloaded)
                                    missing.size == tracks.size ->
                                        stringResource(Res.string.download_all_count, tracks.size)
                                    else ->
                                        stringResource(Res.string.download_missing_count, missing.size)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(start = 10.dp),
                            )
                        }
                        if (totalDurationMs > 0) {
                            val estimate = remember(totalDurationMs) { estimateDownloadBytes(totalDurationMs) }
                            val free = remember(totalDurationMs) { freeDiskBytes() }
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
                item { MetadataSectionTitle(stringResource(Res.string.tracks)) }
                itemsIndexed(tracks, key = { index, track -> "${track.id}-$index" }) { index, track ->
                    TrackRow(
                        title = track.name,
                        artists = track.artists,
                        trackNumber = (index + 1).toString(),
                        explicit = track.explicit,
                        artworkUrl = track.imageUrl.ifBlank { null },
                        download = tasks.firstOrNull { it.url == track.url },
                        downloaded = songs.findDownloaded(track.url),
                        spotifyUrl = track.url,
                        onRedownload = onRedownload,
                        onOpen = { onOpenTrack(track.id) },
                        onDownload = { onDownload(track.url) },
                    )
                }
                if (tracks.size < total) {
                    item(key = "more") {
                        LaunchedEffect(tracks.size, total) { loadMore() }
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }
    }
}

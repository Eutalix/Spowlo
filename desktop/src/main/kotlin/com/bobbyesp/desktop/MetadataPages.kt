package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamratzman.spotify.models.Album
import com.adamratzman.spotify.models.Artist
import com.adamratzman.spotify.models.Playlist
import com.adamratzman.spotify.models.SimpleAlbum
import com.adamratzman.spotify.models.SimpleTrack
import com.adamratzman.spotify.models.Track
import com.bobbyesp.library.domain.model.SpotifySong
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyWebApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private data class TrackEntry(
    val id: String,
    val title: String,
    val artists: String,
    val durationMs: Int,
    val explicit: Boolean,
    val url: String,
    val artworkUrl: String?,
    val trackNumber: String?,
    val albumName: String = "",
)

private fun SimpleTrack.toEntry(artworkUrl: String?, albumName: String = ""): TrackEntry = TrackEntry(
    id = id,
    title = name,
    artists = artists.joinToString(", ") { it.name },
    durationMs = durationMs,
    explicit = explicit,
    url = externalUrls.spotify ?: spotifyTrackUrl(id),
    artworkUrl = artworkUrl,
    trackNumber = trackNumber.takeIf { it > 0 }?.toString(),
    albumName = albumName,
)

private fun Track.toEntry(): TrackEntry = TrackEntry(
    id = id,
    title = name,
    artists = artists.joinToString(", ") { it.name },
    durationMs = durationMs,
    explicit = explicit,
    url = externalUrls.spotify ?: spotifyTrackUrl(id),
    artworkUrl = album.images.firstOrNull()?.url,
    trackNumber = trackNumber.takeIf { it > 0 }?.toString(),
    albumName = album.name,
)

private fun List<TrackEntry>.totalDurationMs(): Long = sumOf { it.durationMs.toLong() }

private suspend fun loadAlbumTracks(albumId: String): List<SimpleTrack> {
    val all = mutableListOf<SimpleTrack>()
    var offset = 0
    while (offset < 200) {
        val page = SpotifyWebApi.getAlbumTracks(albumId, SpotifyWebApi.ALBUM_PAGE_SIZE, offset)
        if (page.items.isEmpty()) break
        all += page.items
        offset += page.items.size
        if (offset >= page.total) break
    }
    return all
}

private suspend fun loadDiscography(artistId: String): List<SimpleAlbum> {
    val all = LinkedHashMap<String, SimpleAlbum>()
    var offset = 0
    while (offset < 1000) {
        val page = SpotifyWebApi.getArtistDiscography(artistId, offset)
        if (page.items.isEmpty()) break
        page.items.forEach { release -> all[release.id] = release }
        offset += SpotifyWebApi.DISCOGRAPHY_PAGE_SIZE
        if (offset >= page.total) break
    }
    return all.values.toList()
}

private fun TrackEntry.toSpotifySong(albumName: String = ""): SpotifySong {
    val names = artists.split(", ").map { it.trim() }.filter { it.isNotBlank() }
    return SpotifySong(
        name = title,
        artist = names.firstOrNull().orEmpty(),
        artists = names,
        album_name = albumName,
        duration = durationMs / 1000.0,
        explicit = explicit,
        song_id = id,
        url = url,
        cover_url = artworkUrl.orEmpty(),
        track_number = trackNumber?.toIntOrNull(),
    )
}

@Composable
fun AlbumScreen(
    id: String,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenTrack: (String) -> Unit,
    onDownload: (String) -> Unit,
    onDownloadSongs: (String, List<SpotifySong>, String) -> Unit,
    onCancel: (String) -> Unit,
    onRedownload: (DownloadedSong) -> Unit,
    songs: List<DownloadedSong>,
    tasks: List<DownloadManager.Task>,
) {
    var album by remember(id) { mutableStateOf<Album?>(null) }
    var tracks by remember(id) { mutableStateOf<List<SimpleTrack>>(emptyList()) }
    var totalTracks by remember(id) { mutableIntStateOf(0) }
    var fetchedCount by remember(id) { mutableIntStateOf(0) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var loadingTracks by remember(id) { mutableStateOf(false) }
    var preparingDownload by remember(id) { mutableStateOf(false) }
    var pendingSongs by remember(id) { mutableStateOf<List<TrackEntry>?>(null) }
    var requestedKey by remember(id) { mutableStateOf(spotifyAlbumUrl(id)) }
    var reload by remember(id) { mutableIntStateOf(0) }
    val trackMutex = remember(id) { Mutex() }
    val scope = rememberCoroutineScope()

    val loadNextPage: suspend () -> Boolean = {
        trackMutex.withLock {
            if (loadingTracks || (totalTracks > 0 && fetchedCount >= totalTracks)) {
                false
            } else {
                loadingTracks = true
                val page = runCatching {
                    withContext(Dispatchers.IO) {
                        SpotifyWebApi.getAlbumTracks(id, SpotifyWebApi.ALBUM_PAGE_SIZE, fetchedCount)
                    }
                }.getOrNull()
                var added = false
                if (page == null) {
                    totalTracks = fetchedCount
                } else {
                    if (page.items.isNotEmpty()) {
                        tracks = tracks + page.items
                        fetchedCount += page.items.size
                        added = true
                    }
                    if (page.total > 0) totalTracks = page.total
                }
                loadingTracks = false
                added
            }
        }
    }

    LaunchedEffect(id, reload) {
        loading = true
        error = null
        tracks = emptyList()
        totalTracks = 0
        fetchedCount = 0
        loadingTracks = false
        preparingDownload = false
        pendingSongs = null
        requestedKey = spotifyAlbumUrl(id)
        val metadata = runCatching { withContext(Dispatchers.IO) { SpotifyWebApi.getAlbum(id) } }
            .onFailure { error = it.message ?: desktopString(Res.string.fetch_info_error_msg) }
            .getOrNull()
        album = metadata
        if (metadata != null) {
            totalTracks = maxOf(metadata.totalTracks, metadata.tracks.total)
            loadNextPage()
        }
        loading = false
    }

    val data = album
    val artworkUrl = data?.images?.firstOrNull()?.url
    val seed = rememberArtworkSeed(artworkUrl)
    val startDownload: (List<TrackEntry>, List<TrackEntry>) -> Unit = { all, missingNow ->
        val albumUrl = spotifyAlbumUrl(id)
        if (missingNow.size == all.size) {
            requestedKey = albumUrl
            onDownload(albumUrl)
        } else {
            requestedKey = "$albumUrl#missing"
            onDownloadSongs(
                data?.name.orEmpty(),
                missingNow.map { it.toSpotifySong(it.albumName) },
                requestedKey,
            )
        }
    }

    MetadataScreen(
        title = data?.name ?: "",
        onBack = onBack,
        artworkUrl = artworkUrl,
        spotifyUrl = spotifyAlbumUrl(id),
        seed = seed,
    ) { listState ->
        when {
            loading -> LoadingState()
            error != null -> ErrorState(error!!, onRetry = { reload++ })
            data != null -> {
                val entries = tracks.map { it.toEntry(artworkUrl) }
                val albumUrl = spotifyAlbumUrl(data.id)
                val allLoaded = totalTracks <= 0 || fetchedCount >= totalTracks
                val hasMore = !allLoaded
                val missing = entries.filter { songs.findDownloaded(it.url) == null }
                val allDownloaded = allLoaded && entries.isNotEmpty() && missing.isEmpty()
                val downloadCount = if (totalTracks > 0) totalTracks else entries.size
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item {
                        MetadataHero(
                            title = data.name,
                            artworkUrl = artworkUrl,
                            scrollState = listState,
                        ) {
                            MetadataArtistLine(data.artists, onOpenArtist)
                            MetadataMetaLine(
                                data.releaseDateYear(),
                                pluralStringResource(Res.plurals.song_count, downloadCount, downloadCount),
                                formatCollectionDuration(entries.totalDurationMs()),
                            )
                        }
                    }
                    item {
                        CollectionDownloadActions(
                            label = when {
                                !allLoaded && missing.isNotEmpty() ->
                                    stringResource(Res.string.download_missing_count_plus, missing.size)
                                !allLoaded -> stringResource(Res.string.download_missing)
                                missing.isNotEmpty() && missing.size < entries.size ->
                                    stringResource(Res.string.download_missing_count, missing.size)
                                else -> stringResource(Res.string.download_album_count, downloadCount)
                            },
                            url = albumUrl,
                            downloadKey = requestedKey,
                            durationMs = if (allLoaded) missing.totalDurationMs() else entries.totalDurationMs(),
                            tasks = tasks,
                            allDownloaded = allDownloaded,
                            preparing = preparingDownload,
                            onCancel = {
                                tasks.lastOrNull { it.url == requestedKey }?.id?.let(onCancel)
                            },
                            onDownload = {
                                if (!preparingDownload) {
                                    scope.launch {
                                        preparingDownload = true
                                        val visibleMissing = entries.count { songs.findDownloaded(it.url) == null }
                                        while (loadNextPage()) Unit
                                        val allEntries = tracks.map { it.toEntry(artworkUrl) }
                                        val missingNow = allEntries.filter { songs.findDownloaded(it.url) == null }
                                        preparingDownload = false
                                        if (missingNow.isEmpty()) return@launch
                                        if (missingNow.size >= 20 &&
                                            missingNow.size >= maxOf(visibleMissing, 1) * 2
                                        ) {
                                            pendingSongs = missingNow
                                        } else {
                                            startDownload(allEntries, missingNow)
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    item { MetadataSectionTitle(stringResource(Res.string.tracks)) }
                    itemsIndexed(entries, key = { index, item -> "${item.id}-$index" }) { index, entry ->
                        TrackRow(
                            title = entry.title,
                            artists = entry.artists,
                            trackNumber = (index + 1).toString(),
                            explicit = entry.explicit,
                            download = tasks.firstOrNull { it.url == entry.url },
                            downloaded = songs.findDownloaded(entry.url),
                            spotifyUrl = entry.url,
                            onRedownload = onRedownload,
                            onOpen = { onOpenTrack(entry.id) },
                            onDownload = { onDownload(entry.url) },
                        )
                    }
                    if (hasMore) {
                        item(key = "load-more") {
                            LaunchedEffect(fetchedCount, totalTracks) { loadNextPage() }
                            LoadingRow()
                        }
                    }
                }
            }
        }
    }

    pendingSongs?.let { selection ->
        DownloadManyDialog(
            count = selection.size,
            durationMs = selection.totalDurationMs(),
            onDismiss = { pendingSongs = null },
            onConfirm = {
                pendingSongs = null
                startDownload(tracks.map { it.toEntry(artworkUrl) }, selection)
            },
        )
    }
}

@Composable
fun PlaylistScreen(
    id: String,
    onBack: () -> Unit,
    onOpenTrack: (String) -> Unit,
    onDownload: (String) -> Unit,
    onDownloadSongs: (String, List<SpotifySong>, String) -> Unit,
    onCancel: (String) -> Unit,
    onRedownload: (DownloadedSong) -> Unit,
    songs: List<DownloadedSong>,
    tasks: List<DownloadManager.Task>,
) {
    var playlist by remember(id) { mutableStateOf<Playlist?>(null) }
    var tracks by remember(id) { mutableStateOf<List<Track>>(emptyList()) }
    var totalTracks by remember(id) { mutableIntStateOf(0) }
    var fetchedCount by remember(id) { mutableIntStateOf(0) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var loadingTracks by remember(id) { mutableStateOf(false) }
    var preparingDownload by remember(id) { mutableStateOf(false) }
    var pendingSongs by remember(id) { mutableStateOf<List<TrackEntry>?>(null) }
    var requestedKey by remember(id) { mutableStateOf(spotifyPlaylistUrl(id)) }
    var reload by remember(id) { mutableIntStateOf(0) }
    val trackMutex = remember(id) { Mutex() }
    val scope = rememberCoroutineScope()

    val loadNextPage: suspend () -> Boolean = {
        trackMutex.withLock {
            if (loadingTracks || (totalTracks > 0 && fetchedCount >= totalTracks)) {
                false
            } else {
                loadingTracks = true
                val page = runCatching {
                    withContext(Dispatchers.IO) {
                        SpotifyWebApi.getPlaylistTracks(
                            id,
                            SpotifyWebApi.PLAYLIST_PAGE_SIZE,
                            fetchedCount,
                            account = true,
                        )
                    }
                }.getOrNull()
                var added = false
                if (page == null) {
                    totalTracks = fetchedCount
                } else {
                    val pageTracks = page.items.mapNotNull { it.track?.asTrack }
                    if (pageTracks.isNotEmpty()) tracks = tracks + pageTracks
                    if (page.items.isNotEmpty()) {
                        fetchedCount += page.items.size
                        added = true
                    }
                    if (page.total > 0) totalTracks = page.total
                }
                loadingTracks = false
                added
            }
        }
    }

    LaunchedEffect(id, reload) {
        loading = true
        error = null
        tracks = emptyList()
        totalTracks = 0
        fetchedCount = 0
        loadingTracks = false
        preparingDownload = false
        pendingSongs = null
        requestedKey = spotifyPlaylistUrl(id)
        val metadata = runCatching {
            withContext(Dispatchers.IO) { SpotifyWebApi.getPlaylist(id, account = true) }
        }.onFailure { error = it.message ?: desktopString(Res.string.fetch_info_error_msg) }.getOrNull()
        playlist = metadata
        if (metadata != null) {
            totalTracks = metadata.tracks.total
            loadNextPage()
        }
        loading = false
    }

    val data = playlist
    val artworkUrl = data?.images?.firstOrNull()?.url
    val seed = rememberArtworkSeed(artworkUrl)
    val startDownload: (List<TrackEntry>, List<TrackEntry>) -> Unit = { all, missingNow ->
        val playlistUrl = spotifyPlaylistUrl(id)
        if (missingNow.size == all.size) {
            requestedKey = playlistUrl
            onDownload(playlistUrl)
        } else {
            requestedKey = "$playlistUrl#missing"
            onDownloadSongs(
                data?.name.orEmpty(),
                missingNow.map { it.toSpotifySong(it.albumName) },
                requestedKey,
            )
        }
    }

    MetadataScreen(
        title = data?.name ?: "",
        onBack = onBack,
        artworkUrl = artworkUrl,
        spotifyUrl = spotifyPlaylistUrl(id),
        seed = seed,
    ) { listState ->
        when {
            loading -> LoadingState()
            error != null -> ErrorState(error!!, onRetry = { reload++ })
            data != null -> {
                val entries = tracks.map { it.toEntry() }
                val playlistUrl = spotifyPlaylistUrl(data.id)
                val allLoaded = totalTracks <= 0 || fetchedCount >= totalTracks
                val hasMore = !allLoaded
                val missing = entries.filter { songs.findDownloaded(it.url) == null }
                val allDownloaded = allLoaded && entries.isNotEmpty() && missing.isEmpty()
                val downloadCount = if (totalTracks > 0) totalTracks else entries.size
                val trackCountLabel = pluralStringResource(Res.plurals.song_count, downloadCount, downloadCount)
                val description = data.description.orEmpty()
                    .replace(Regex("<[^>]+>"), "")
                    .trim()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item {
                        MetadataHero(
                            title = data.name,
                            artworkUrl = artworkUrl,
                            scrollState = listState,
                        ) {
                            MetadataOwnerLine(
                                name = data.owner?.displayName?.takeIf { it.isNotBlank() } ?: "Spotify",
                                imageUrl = data.owner?.images?.firstOrNull()?.url.orEmpty(),
                            )
                            MetadataMetaLine(
                                data.followers.total?.takeIf { it > 0 }
                                    ?.let { "${formatCount(it)} ${stringResource(Res.string.followers).lowercase()}" }.orEmpty(),
                                trackCountLabel,
                                formatCollectionDuration(entries.totalDurationMs()),
                            )
                            if (description.isNotBlank()) {
                                Text(
                                    text = description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    item {
                        CollectionDownloadActions(
                            label = when {
                                !allLoaded && missing.isNotEmpty() ->
                                    stringResource(Res.string.download_missing_count_plus, missing.size)
                                !allLoaded -> stringResource(Res.string.download_missing)
                                missing.isNotEmpty() && missing.size < entries.size ->
                                    stringResource(Res.string.download_missing_count, missing.size)
                                else -> stringResource(Res.string.download_playlist_count, downloadCount)
                            },
                            url = playlistUrl,
                            downloadKey = requestedKey,
                            durationMs = if (allLoaded) missing.totalDurationMs() else entries.totalDurationMs(),
                            tasks = tasks,
                            allDownloaded = allDownloaded,
                            preparing = preparingDownload,
                            onCancel = {
                                tasks.lastOrNull { it.url == requestedKey }?.id?.let(onCancel)
                            },
                            onDownload = {
                                if (!preparingDownload) {
                                    scope.launch {
                                        preparingDownload = true
                                        val visibleMissing = entries.count { songs.findDownloaded(it.url) == null }
                                        while (loadNextPage()) Unit
                                        val allEntries = tracks.map { it.toEntry() }
                                        val missingNow = allEntries.filter { songs.findDownloaded(it.url) == null }
                                        preparingDownload = false
                                        if (missingNow.isEmpty()) return@launch
                                        if (missingNow.size >= 20 &&
                                            missingNow.size >= maxOf(visibleMissing, 1) * 2
                                        ) {
                                            pendingSongs = missingNow
                                        } else {
                                            startDownload(allEntries, missingNow)
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    item { MetadataSectionTitle(stringResource(Res.string.tracks)) }
                    itemsIndexed(entries, key = { index, item -> "${item.id}-$index" }) { index, entry ->
                        TrackRow(
                            title = entry.title,
                            artists = entry.artists,
                            trackNumber = (index + 1).toString(),
                            explicit = entry.explicit,
                            artworkUrl = entry.artworkUrl,
                            download = tasks.firstOrNull { it.url == entry.url },
                            downloaded = songs.findDownloaded(entry.url),
                            spotifyUrl = entry.url,
                            onRedownload = onRedownload,
                            onOpen = { onOpenTrack(entry.id) },
                            onDownload = { onDownload(entry.url) },
                        )
                    }
                    if (hasMore) {
                        item(key = "load-more") {
                            LaunchedEffect(fetchedCount, totalTracks) { loadNextPage() }
                            LoadingRow()
                        }
                    }
                }
            }
        }
    }

    pendingSongs?.let { selection ->
        DownloadManyDialog(
            count = selection.size,
            durationMs = selection.totalDurationMs(),
            onDismiss = { pendingSongs = null },
            onConfirm = {
                pendingSongs = null
                startDownload(tracks.map { it.toEntry() }, selection)
            },
        )
    }
}

@Composable
fun ArtistScreen(
    id: String,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenTrack: (String) -> Unit,
    onDownload: (String) -> Unit,
    onDownloadSongs: (String, List<SpotifySong>, String) -> Unit,
    onCancel: (String) -> Unit,
    onRedownload: (DownloadedSong) -> Unit,
    songs: List<DownloadedSong>,
    tasks: List<DownloadManager.Task>,
) {
    var artist by remember(id) { mutableStateOf<Artist?>(null) }
    var topTracks by remember(id) { mutableStateOf<List<Track>>(emptyList()) }
    var releases by remember(id) { mutableStateOf<List<SimpleAlbum>>(emptyList()) }
    var extraSongs by remember(id) { mutableStateOf<List<TrackEntry>>(emptyList()) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var loadingReleases by remember(id) { mutableStateOf(true) }
    var loadingSongs by remember(id) { mutableStateOf(false) }
    var allSongsLoaded by remember(id) { mutableStateOf(false) }
    var reload by remember(id) { mutableIntStateOf(0) }
    var tab by remember(id) { mutableIntStateOf(0) }
    var showAllAlbums by remember(id) { mutableStateOf(false) }
    var showAllSingles by remember(id) { mutableStateOf(false) }
    var showAllSongs by remember(id) { mutableStateOf(false) }
    var preparingDownload by remember(id) { mutableStateOf(false) }
    var pendingSongs by remember(id) { mutableStateOf<List<TrackEntry>?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(id, reload) {
        loading = true
        error = null
        runCatching { withContext(Dispatchers.IO) { SpotifyWebApi.getArtist(id) } }
            .onSuccess { artist = it }
            .onFailure { error = it.message ?: desktopString(Res.string.fetch_info_error_msg) }
        topTracks = runCatching { withContext(Dispatchers.IO) { SpotifyWebApi.getArtistTopTracks(id) } }
            .getOrDefault(emptyList())
        loading = false
    }

    LaunchedEffect(id, reload) {
        loadingReleases = true
        extraSongs = emptyList()
        allSongsLoaded = false
        showAllSongs = false
        showAllAlbums = false
        showAllSingles = false
        releases = runCatching { withContext(Dispatchers.IO) { loadDiscography(id) } }
            .getOrDefault(emptyList())
        loadingReleases = false
    }

    val albums = releases.filter { it.albumType.name.lowercase() != "single" && it.albumType.name.lowercase() != "compilation" && it.albumType.name.lowercase() != "appears_on" }
    val singles = releases.filter { it.albumType.name.lowercase() == "single" }

    val ensureAllSongs: suspend () -> List<TrackEntry> = {
        if (allSongsLoaded) {
            topTracks.map { it.toEntry() } + extraSongs
        } else {
            loadingSongs = true
            val seen = topTracks.mapTo(HashSet()) { it.id }
            val loaded = mutableListOf<TrackEntry>()
            for (chunk in releases.chunked(4)) {
                val results = coroutineScope {
                    chunk.map { release ->
                        async(Dispatchers.IO) { release to loadAlbumTracks(release.id) }
                    }.awaitAll()
                }
                results.forEach { (release, tracks) ->
                    tracks.forEach { track ->
                        if (seen.add(track.id)) {
                            loaded += track.toEntry(release.images.firstOrNull()?.url, release.name)
                        }
                    }
                }
            }
            extraSongs = loaded
            allSongsLoaded = true
            loadingSongs = false
            topTracks.map { it.toEntry() } + loaded
        }
    }

    val data = artist
    val artworkUrl = data?.images?.firstOrNull()?.url
    val seed = rememberArtworkSeed(artworkUrl)
    MetadataScreen(
        title = data?.name ?: "",
        onBack = onBack,
        artworkUrl = artworkUrl,
        spotifyUrl = "https://open.spotify.com/artist/$id",
        seed = seed,
    ) { listState ->
        when {
            loading -> LoadingState()
            error != null -> ErrorState(error!!, onRetry = { reload++ })
            data != null -> {
                val topEntries = topTracks.map { it.toEntry() }
                val visibleSongs = if (showAllSongs) topEntries + extraSongs else topEntries
                val knownSongs = topEntries + extraSongs
                val missingKnown = visibleSongs.filter { songs.findDownloaded(it.url) == null }
                val allKnownMissing = allSongsLoaded && knownSongs.none { songs.findDownloaded(it.url) == null }
                val downloadKey = "spotify:artist:$id#missing"
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item {
                        MetadataHero(
                            title = data.name,
                            artworkUrl = artworkUrl,
                            artworkShape = CircleShape,
                            scrollState = listState,
                        ) {
                            MetadataMetaLine(
                                data.followers.total?.takeIf { it > 0 }
                                    ?.let { "${formatCount(it)} ${stringResource(Res.string.followers).lowercase()}" }.orEmpty(),
                                SpotifyWebApi.monthlyListeners(id)?.takeIf { it > 0 }
                                    ?.let {
                                    "${formatCount(it.toInt())} " +
                                        stringResource(Res.string.artist_monthly_listeners).lowercase()
                                }.orEmpty(),
                            )
                        }
                    }
                    item {
                        TabRow(
                            selectedTabIndex = tab,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            containerColor = Color.Transparent,
                            divider = {},
                        ) {
                            Tab(
                                selected = tab == 0,
                                onClick = { tab = 0 },
                                text = { Text(stringResource(Res.string.artist_releases)) },
                            )
                            Tab(
                                selected = tab == 1,
                                onClick = { tab = 1 },
                                text = { Text(stringResource(Res.string.tracks)) },
                            )
                        }
                    }

                    if (tab == 0) {
                        if (albums.isNotEmpty()) {
                            item { MetadataSectionTitle(stringResource(Res.string.albums)) }
                            val visible = if (showAllAlbums) albums else albums.take(6)
                            items(visible, key = { "album-${it.id}" }) { release ->
                                ReleaseRow(release, onOpenAlbum)
                            }
                            if (albums.size > 6) {
                                item {
                                    ShowAllToggle(
                                        expanded = showAllAlbums,
                                        label = if (showAllAlbums) stringResource(Res.string.show_fewer_albums)
                                        else stringResource(Res.string.show_all_albums),
                                        onClick = { showAllAlbums = !showAllAlbums },
                                    )
                                }
                            }
                        }
                        if (singles.isNotEmpty()) {
                            item { MetadataSectionTitle(stringResource(Res.string.singles_and_eps)) }
                            val visible = if (showAllSingles) singles else singles.take(5)
                            items(visible, key = { "single-${it.id}" }) { release ->
                                ReleaseRow(release, onOpenAlbum)
                            }
                            if (singles.size > 5) {
                                item {
                                    ShowAllToggle(
                                        expanded = showAllSingles,
                                        label = if (showAllSingles) stringResource(Res.string.show_fewer_singles)
                                        else stringResource(Res.string.show_all_singles),
                                        onClick = { showAllSingles = !showAllSingles },
                                    )
                                }
                            }
                        }
                        if (loadingReleases || (albums.isEmpty() && singles.isEmpty())) {
                            item { LoadingRow() }
                        }
                    } else {
                        item {
                            CollectionDownloadActions(
                                label = if (!allSongsLoaded || missingKnown.size == visibleSongs.size) {
                                    stringResource(Res.string.download_all_songs)
                                } else {
                                    stringResource(Res.string.download_missing_count, missingKnown.size)
                                },
                                url = "spotify:artist:$id",
                                downloadKey = downloadKey,
                                durationMs = missingKnown.totalDurationMs(),
                                tasks = tasks,
                                allDownloaded = allKnownMissing,
                                preparing = preparingDownload,
                                onCancel = {
                                    tasks.lastOrNull { it.url == downloadKey }?.id?.let(onCancel)
                                },
                                onDownload = {
                                    if (!preparingDownload) {
                                        scope.launch {
                                            preparingDownload = true
                                            val all = runCatching { ensureAllSongs() }.getOrDefault(emptyList())
                                            preparingDownload = false
                                            val missing = all.filter { songs.findDownloaded(it.url) == null }
                                            if (missing.isEmpty()) return@launch
                                            val shown = visibleSongs.size
                                            if (missing.size >= 20 && missing.size >= maxOf(shown, 1) * 2) {
                                                pendingSongs = missing
                                            } else {
                                                onDownloadSongs(
                                                    data.name,
                                                    missing.map { it.toSpotifySong(it.albumName) },
                                                    downloadKey,
                                                )
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }

                        itemsIndexed(visibleSongs, key = { _, item -> item.id }) { _, entry ->
                            TrackRow(
                                title = entry.title,
                                artists = entry.albumName.ifBlank { entry.artists },
                                explicit = entry.explicit,
                                artworkUrl = entry.artworkUrl,
                                durationMs = entry.durationMs,
                                download = tasks.firstOrNull { it.url == entry.url },
                                downloaded = songs.findDownloaded(entry.url),
                                spotifyUrl = entry.url,
                                onRedownload = onRedownload,
                                onOpen = { onOpenTrack(entry.id) },
                                onDownload = { onDownload(entry.url) },
                            )
                        }

                        if (releases.isNotEmpty()) {
                            item {
                                ShowAllToggle(
                                    expanded = showAllSongs,
                                    label = if (showAllSongs) stringResource(Res.string.show_fewer_songs)
                                    else stringResource(Res.string.show_all_songs),
                                    onClick = {
                                        showAllSongs = !showAllSongs
                                        if (showAllSongs && !allSongsLoaded) {
                                            scope.launch { ensureAllSongs() }
                                        }
                                    },
                                )
                            }
                        }
                        if (loadingSongs) {
                            item { LoadingRow() }
                        }
                    }
                }
            }
        }
    }

    pendingSongs?.let { selection ->
        DownloadManyDialog(
            count = selection.size,
            durationMs = selection.totalDurationMs(),
            onDismiss = { pendingSongs = null },
            onConfirm = {
                pendingSongs = null
                onDownloadSongs(
                    data?.name.orEmpty(),
                    selection.map { it.toSpotifySong(it.albumName) },
                    "spotify:artist:$id#missing",
                )
            },
        )
    }
}

@Composable
private fun ReleaseRow(release: SimpleAlbum, onOpenAlbum: (String) -> Unit) {
    CollectionRow(
        imageUrl = release.images.firstOrNull()?.url,
        title = release.name,
        subtitle = listOfNotNull(
            albumTypeLabel(release.albumType.name),
            release.releaseDate?.year?.toString(),
            release.totalTracks?.takeIf { it > 0 }?.let { count ->
                pluralStringResource(Res.plurals.song_count, count, count)
            },
        ).joinToString(" · "),
        onClick = { onOpenAlbum(release.id) },
    )
}

@Composable
private fun ShowAllToggle(expanded: Boolean, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        TextButton(onClick = onClick) {
            Text(label, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(4.dp))
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun albumTypeLabel(name: String): String = when (name.lowercase()) {
    "single" -> stringResource(Res.string.single)
    "compilation" -> stringResource(Res.string.album_type_compilation)
    "ep" -> stringResource(Res.string.album_type_ep)
    else -> stringResource(Res.string.album)
}

@Composable
private fun LoadingRow() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(stringResource(Res.string.loading), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
fun TrackScreen(
    id: String,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onDownload: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRedownload: (DownloadedSong) -> Unit,
    songs: List<DownloadedSong>,
    tasks: List<DownloadManager.Task>,
) {
    var track by remember(id) { mutableStateOf<Track?>(null) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var reload by remember(id) { mutableIntStateOf(0) }
    var deleteTarget by remember { mutableStateOf<DownloadedSong?>(null) }
    var redownloadTarget by remember { mutableStateOf<DownloadedSong?>(null) }

    LaunchedEffect(id, reload) {
        loading = true
        error = null
        runCatching { withContext(Dispatchers.IO) { SpotifyWebApi.getTrack(id) } }
            .onSuccess { track = it }
            .onFailure { error = it.message ?: desktopString(Res.string.fetch_info_error_msg) }
        loading = false
    }

    val data = track
    val artworkUrl = data?.album?.images?.firstOrNull()?.url
    val seed = rememberArtworkSeed(artworkUrl)
    val saved = songs.findDownloaded(spotifyTrackUrl(id))
    MetadataScreen(
        title = data?.name ?: "",
        onBack = onBack,
        artworkUrl = artworkUrl,
        spotifyUrl = spotifyTrackUrl(id),
        seed = seed,
    ) { listState ->
        when {
            loading -> LoadingState()
            error != null -> ErrorState(error!!, onRetry = { reload++ })
            data != null -> {
                val entry = data.toEntry()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item {
                        MetadataHero(
                            title = data.name,
                            artworkUrl = artworkUrl,
                            scrollState = listState,
                        ) {
                            MetadataArtistLine(data.artists, onOpenArtist)
                            MetadataMetaLine(
                                formatDuration(data.durationMs),
                                if (data.explicit) stringResource(Res.string.explicit) else "",
                            )
                        }
                    }
                    item {
                        if (saved != null) {
                            SavedTrackCard(
                                song = saved,
                                onPlay = { openPath(saved.songPath) },
                                onReveal = { showInFolder(saved.songPath) },
                                onRedownload = { redownloadTarget = saved },
                                onDelete = { deleteTarget = saved },
                            )
                        } else {
                            CollectionDownloadActions(
                                label = stringResource(Res.string.download),
                                url = entry.url,
                                durationMs = entry.durationMs.toLong(),
                                tasks = tasks,
                                onDownload = { onDownload(entry.url) },
                                onCancel = {
                                    tasks.lastOrNull { it.url == entry.url }?.id?.let(onCancel)
                                },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                    }
                    item { MetadataSectionTitle(stringResource(Res.string.track_details)) }
                    item {
                        MetadataDetailCard {
                            MetadataDetailRow(
                                label = stringResource(Res.string.album),
                                value = data.album.name,
                                onClick = { onOpenAlbum(data.album.id) },
                            )
                            MetadataDetailRow(
                                label = stringResource(Res.string.artists),
                                value = data.artists.joinToString(", ") { it.name },
                                onClick = data.artists.firstOrNull()?.let { artist ->
                                    { onOpenArtist(artist.id) }
                                },
                            )
                            MetadataDetailRow(stringResource(Res.string.track_duration), formatDuration(data.durationMs))
                            val totalTracks = data.album.totalTracks ?: 0
                            if (data.trackNumber > 0 && totalTracks > 0) {
                                MetadataDetailRow(
                                    stringResource(Res.string.track_number),
                                    stringResource(Res.string.track_number_of, data.trackNumber, totalTracks),
                                )
                            }
                            data.album.releaseDate?.year?.toString()?.let { year ->
                                MetadataDetailRow(stringResource(Res.string.release_date), year)
                            }
                            if (data.explicit) {
                                MetadataDetailRow(stringResource(Res.string.explicit), stringResource(Res.string.yes))
                            }
                        }
                    }
                    item { Spacer(Modifier.padding(bottom = 16.dp)) }
                }
            }
        }
    }

    deleteTarget?.let { song ->
        val size = runCatching { song.file.length() }.getOrDefault(0L)
        val folder = song.file.parentFile?.absolutePath.orEmpty()
        ActionDialog(
            onDismissRequest = { deleteTarget = null },
            icon = Icons.Outlined.DeleteOutline,
            title = stringResource(Res.string.delete_song_title, song.songName),
            supportingText = if (size > 0) {
                stringResource(Res.string.delete_song_message, folder, fileSizeText(size))
            } else {
                stringResource(Res.string.delete_song_message_no_size, folder)
            },
            confirmText = stringResource(Res.string.delete),
            onConfirm = {
                deleteTarget = null
                LibraryStore.delete(listOf(song.id), deleteFile = true)
            },
        )
    }

    redownloadTarget?.let { song ->
        ActionDialog(
            onDismissRequest = { redownloadTarget = null },
            icon = Icons.Outlined.Refresh,
            title = stringResource(Res.string.redownload_named_title, song.songName),
            supportingText = stringResource(Res.string.redownload_replace_file),
            confirmText = stringResource(Res.string.redownload),
            onConfirm = {
                redownloadTarget = null
                onRedownload(song)
            },
        )
    }
}

@Composable
private fun SavedTrackCard(
    song: DownloadedSong,
    onPlay: () -> Unit,
    onReveal: () -> Unit,
    onRedownload: () -> Unit,
    onDelete: () -> Unit,
) {
    val available = song.exists()
    val size = remember(song.songPath) { runCatching { song.file.length() }.getOrDefault(0L) }
    val savedAt = remember(song.downloadedAt) {
        if (song.downloadedAt <= 0) "" else DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .format(Instant.ofEpochMilli(song.downloadedAt).atZone(ZoneId.systemDefault()).toLocalDate())
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onPlay,
                enabled = available,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.play_file))
            }
            OutlinedButton(
                onClick = onReveal,
                enabled = available,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.show_in_folder))
            }
            SavedTrackMenu(onRedownload = onRedownload, onDelete = onDelete)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (available) {
                stringResource(Res.string.saved_to, song.file.parentFile?.absolutePath.orEmpty())
            } else {
                stringResource(Res.string.file_unavailable)
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (available) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
        if (available) {
            val details = listOfNotNull(
                song.format.uppercase().takeIf { it.isNotBlank() },
                fileSizeText(size).takeIf { size > 0 },
                savedAt.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (details.isNotBlank()) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SavedTrackMenu(onRedownload: () -> Unit, onDelete: () -> Unit) {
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
                text = { Text(stringResource(Res.string.redownload)) },
                leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                onClick = {
                    expanded = false
                    onRedownload()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    expanded = false
                    onDelete()
                },
            )
        }
    }
}

private fun Album.releaseDateYear(): String =
    releaseDate?.year?.toString().orEmpty()

private const val MAX_COLLECTION_TRACKS = 5_000

package com.bobbyesp.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamratzman.spotify.models.Album
import com.adamratzman.spotify.models.Artist
import com.adamratzman.spotify.models.Playlist
import com.adamratzman.spotify.models.SimpleAlbum
import com.adamratzman.spotify.models.SimpleTrack
import com.adamratzman.spotify.models.Track
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyWebApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class TrackEntry(
    val id: String,
    val title: String,
    val artists: String,
    val durationMs: Int,
    val explicit: Boolean,
    val url: String,
    val artworkUrl: String?,
    val trackNumber: String?,
)

private fun SimpleTrack.toEntry(artworkUrl: String?): TrackEntry = TrackEntry(
    id = id,
    title = name,
    artists = artists.joinToString(", ") { it.name },
    durationMs = durationMs,
    explicit = explicit,
    url = externalUrls.spotify ?: spotifyTrackUrl(id),
    artworkUrl = artworkUrl,
    trackNumber = trackNumber.takeIf { it > 0 }?.toString(),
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
)

private fun List<TrackEntry>.totalDurationMs(): Long = sumOf { it.durationMs.toLong() }

@Composable
fun AlbumScreen(
    id: String,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenTrack: (String) -> Unit,
    onDownload: (String) -> Unit,
    tasks: List<DownloadManager.Task>,
) {
    var album by remember(id) { mutableStateOf<Album?>(null) }
    var tracks by remember(id) { mutableStateOf<List<SimpleTrack>>(emptyList()) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var reload by remember(id) { mutableIntStateOf(0) }

    LaunchedEffect(id, reload) {
        loading = true
        error = null
        runCatching {
            withContext(Dispatchers.IO) {
                val loaded = SpotifyWebApi.getAlbum(id)
                var all = loaded.tracks.items
                var offset = all.size
                while (all.size < maxOf(loaded.totalTracks, loaded.tracks.total) && offset < MAX_COLLECTION_TRACKS) {
                    val page = SpotifyWebApi.getAlbumTracks(id, SpotifyWebApi.ALBUM_PAGE_SIZE, offset)
                    if (page.items.isEmpty()) break
                    all = all + page.items
                    offset += page.items.size
                }
                loaded to all
            }
        }.onSuccess { (loaded, all) ->
            album = loaded
            tracks = all
        }.onFailure {
            error = it.message ?: "Could not load this album"
        }
        loading = false
    }

    val data = album
    val artworkUrl = data?.images?.firstOrNull()?.url
    val seed = rememberArtworkSeed(artworkUrl)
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
                                "${entries.size} songs",
                                formatCollectionDuration(entries.totalDurationMs()),
                            )
                        }
                    }
                    item {
                        CollectionDownloadActions(
                            label = "Download album (${entries.size} songs)",
                            url = spotifyAlbumUrl(data.id),
                            durationMs = entries.totalDurationMs(),
                            tasks = tasks,
                            onDownload = onDownload,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    item { MetadataSectionTitle("Tracks") }
                    itemsIndexed(entries, key = { index, item -> "${item.id}-$index" }) { index, entry ->
                        TrackRow(
                            title = entry.title,
                            artists = entry.artists,
                            trackNumber = (index + 1).toString(),
                            explicit = entry.explicit,
                            download = tasks.firstOrNull { it.url == entry.url },
                            onOpen = { onOpenTrack(entry.id) },
                            onDownload = { onDownload(entry.url) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistScreen(
    id: String,
    onBack: () -> Unit,
    onOpenTrack: (String) -> Unit,
    onDownload: (String) -> Unit,
    tasks: List<DownloadManager.Task>,
) {
    var playlist by remember(id) { mutableStateOf<Playlist?>(null) }
    var tracks by remember(id) { mutableStateOf<List<Track>>(emptyList()) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var reload by remember(id) { mutableIntStateOf(0) }

    LaunchedEffect(id, reload) {
        loading = true
        error = null
        runCatching {
            withContext(Dispatchers.IO) {
                val loaded = SpotifyWebApi.getPlaylist(id)
                val all = mutableListOf<Track>()
                var offset = 0
                var pages = 0
                while (offset < loaded.tracks.total && offset < MAX_COLLECTION_TRACKS && pages < 60) {
                    val page = if (offset == 0) {
                        loaded.tracks
                    } else {
                        SpotifyWebApi.getPlaylistTracks(id, SpotifyWebApi.PLAYLIST_PAGE_SIZE, offset)
                    }
                    page.items.mapNotNull { it.track?.asTrack }.forEach(all::add)
                    if (page.items.isEmpty()) break
                    offset += page.items.size
                    pages++
                }
                loaded to all
            }
        }.onSuccess { (loaded, all) ->
            playlist = loaded
            tracks = all
        }.onFailure {
            error = it.message ?: "Could not load this playlist"
        }
        loading = false
    }

    val data = playlist
    val artworkUrl = data?.images?.firstOrNull()?.url
    val seed = rememberArtworkSeed(artworkUrl)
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
                                "${entries.size} songs",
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
                            label = "Download playlist (${entries.size} songs)",
                            url = spotifyPlaylistUrl(data.id),
                            durationMs = entries.totalDurationMs(),
                            tasks = tasks,
                            onDownload = onDownload,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    item { MetadataSectionTitle("Tracks") }
                    itemsIndexed(entries, key = { index, item -> "${item.id}-$index" }) { index, entry ->
                        TrackRow(
                            title = entry.title,
                            artists = entry.artists,
                            trackNumber = (index + 1).toString(),
                            explicit = entry.explicit,
                            artworkUrl = entry.artworkUrl,
                            download = tasks.firstOrNull { it.url == entry.url },
                            onOpen = { onOpenTrack(entry.id) },
                            onDownload = { onDownload(entry.url) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ArtistScreen(
    id: String,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenTrack: (String) -> Unit,
    onDownload: (String) -> Unit,
    tasks: List<DownloadManager.Task>,
) {
    var artist by remember(id) { mutableStateOf<Artist?>(null) }
    var topTracks by remember(id) { mutableStateOf<List<Track>>(emptyList()) }
    var albums by remember(id) { mutableStateOf<List<SimpleAlbum>>(emptyList()) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var reload by remember(id) { mutableIntStateOf(0) }

    LaunchedEffect(id, reload) {
        loading = true
        error = null
        runCatching {
            withContext(Dispatchers.IO) {
                val loaded = SpotifyWebApi.getArtist(id)
                val top = runCatching { SpotifyWebApi.getArtistTopTracks(id) }.getOrDefault(emptyList())
                val releases = runCatching { SpotifyWebApi.getArtistAlbums(id).items }
                    .getOrDefault(emptyList())
                    .distinctBy { it.id }
                Triple(loaded, top, releases)
            }
        }.onSuccess { (loaded, top, releases) ->
            artist = loaded
            topTracks = top
            albums = releases
        }.onFailure {
            error = it.message ?: "Could not load this artist"
        }
        loading = false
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
                val entries = topTracks.map { it.toEntry() }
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
                                "${formatCount(data.followers.total ?: 0)} followers",
                                data.genres.take(2).joinToString(", "),
                            )
                        }
                    }
                    if (entries.isNotEmpty()) {
                        item { MetadataSectionTitle("Popular") }
                        itemsIndexed(entries, key = { index, item -> "${item.id}-$index" }) { index, entry ->
                            TrackRow(
                                title = entry.title,
                                artists = entry.artists,
                                trackNumber = (index + 1).toString(),
                                durationMs = entry.durationMs,
                                explicit = entry.explicit,
                                artworkUrl = entry.artworkUrl,
                                download = tasks.firstOrNull { it.url == entry.url },
                                onOpen = { onOpenTrack(entry.id) },
                                onDownload = { onDownload(entry.url) },
                            )
                        }
                    }
                    if (albums.isNotEmpty()) {
                        item { MetadataSectionTitle("Albums") }
                        items(albums, key = { "album-${it.id}" }) { release ->
                            CollectionRow(
                                imageUrl = release.images.firstOrNull()?.url,
                                title = release.name,
                                subtitle = listOfNotNull(
                                    release.albumType.name.lowercase().replaceFirstChar { it.uppercase() },
                                    release.releaseDate?.year?.toString(),
                                    release.totalTracks?.let { "$it songs" },
                                ).joinToString(" · "),
                                onClick = { onOpenAlbum(release.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrackScreen(
    id: String,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onDownload: (String) -> Unit,
    tasks: List<DownloadManager.Task>,
) {
    var track by remember(id) { mutableStateOf<Track?>(null) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var reload by remember(id) { mutableIntStateOf(0) }

    LaunchedEffect(id, reload) {
        loading = true
        error = null
        runCatching { withContext(Dispatchers.IO) { SpotifyWebApi.getTrack(id) } }
            .onSuccess { track = it }
            .onFailure { error = it.message ?: "Could not load this track" }
        loading = false
    }

    val data = track
    val artworkUrl = data?.album?.images?.firstOrNull()?.url
    val seed = rememberArtworkSeed(artworkUrl)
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
                        }
                    }
                    item {
                        CollectionDownloadActions(
                            label = "Download track",
                            url = entry.url,
                            durationMs = entry.durationMs.toLong(),
                            tasks = tasks,
                            onDownload = onDownload,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    item { MetadataSectionTitle("Details") }
                    item {
                        MetadataDetailCard {
                            MetadataDetailRow(
                                label = "Album",
                                value = data.album.name,
                                onClick = { onOpenAlbum(data.album.id) },
                            )
                            MetadataDetailRow(
                                label = "Artists",
                                value = data.artists.joinToString(", ") { it.name },
                                onClick = data.artists.firstOrNull()?.let { artist ->
                                    { onOpenArtist(artist.id) }
                                },
                            )
                            MetadataDetailRow("Duration", formatDuration(data.durationMs))
                            MetadataDetailRow(
                                "Track",
                                "${data.trackNumber} of ${data.album.totalTracks}",
                            )
                            data.album.releaseDate?.year?.toString()?.let { year ->
                                MetadataDetailRow("Release date", year)
                            }
                            if (data.explicit) {
                                MetadataDetailRow("Explicit", "Yes")
                            }
                        }
                    }
                    item { Spacer(Modifier.padding(bottom = 16.dp)) }
                }
            }
        }
    }
}

private fun Album.releaseDateYear(): String =
    releaseDate?.year?.toString().orEmpty()

private const val MAX_COLLECTION_TRACKS = 5_000

package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamratzman.spotify.models.Artist
import com.adamratzman.spotify.models.SimpleAlbum
import com.adamratzman.spotify.models.SimplePlaylist
import com.adamratzman.spotify.models.Track
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SearchTopResult
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyWebApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class SearchTab(val label: StringResource) {
    All(Res.string.all),
    Tracks(Res.string.tracks),
    Albums(Res.string.albums),
    Artists(Res.string.artists),
    Playlists(Res.string.playlists),
}

sealed interface SearchUiState {
    data object Idle : SearchUiState
    data object Loading : SearchUiState
    data class Error(val message: String) : SearchUiState
    data class Loaded(
        val tracks: List<Track> = emptyList(),
        val albums: List<SimpleAlbum> = emptyList(),
        val artists: List<Artist> = emptyList(),
        val playlists: List<SimplePlaylist> = emptyList(),
        val top: SearchTopResult? = null,
    ) : SearchUiState
}

/** Kept above the navigation stack so the query and results survive a trip to a metadata page. */
class SearchState {
    var input by mutableStateOf("")
    var active by mutableStateOf(false)
    var query by mutableStateOf("")
    var tab by mutableStateOf(SearchTab.All)
    var reload by mutableIntStateOf(0)
    val listState = LazyListState()
    internal var results by mutableStateOf<SearchUiState>(SearchUiState.Idle)
    internal var loadedKey: String? = null

    internal val albumTrackCounts = mutableStateMapOf<String, Int>()
    internal val artistFollowers = mutableStateMapOf<String, Int>()
    internal val playlistStats = mutableStateMapOf<String, SpotifyWebApi.PlaylistStats>()
    private val albumLoading = mutableSetOf<String>()
    private val artistLoading = mutableSetOf<String>()
    private val playlistLoading = mutableSetOf<String>()
    private val loadSemaphore = Semaphore(4)

    suspend fun loadAlbumTrackCount(albumId: String) {
        if (albumId.isBlank() || albumTrackCounts.containsKey(albumId) || !albumLoading.add(albumId)) return
        try {
            val count = runCatching {
                loadSemaphore.withPermit {
                    withContext(Dispatchers.IO) {
                        SpotifyWebApi.getAlbumTracks(albumId, 1, 0).total
                    }
                }
            }.getOrDefault(0)
            if (count > 0) albumTrackCounts[albumId] = count
        } finally {
            albumLoading.remove(albumId)
        }
    }

    suspend fun loadArtistFollowers(artistId: String) {
        if (artistId.isBlank() || artistFollowers.containsKey(artistId) || !artistLoading.add(artistId)) return
        try {
            val count = runCatching {
                loadSemaphore.withPermit {
                    withContext(Dispatchers.IO) {
                        SpotifyWebApi.getArtist(artistId).followers.total ?: 0
                    }
                }
            }.getOrDefault(0)
            if (count > 0) artistFollowers[artistId] = count
        } finally {
            artistLoading.remove(artistId)
        }
    }

    suspend fun loadPlaylistStats(playlistId: String) {
        if (playlistId.isBlank() || playlistStats.containsKey(playlistId) || !playlistLoading.add(playlistId)) return
        try {
            val stats = runCatching {
                loadSemaphore.withPermit {
                    withContext(Dispatchers.IO) { SpotifyWebApi.getPlaylistStats(playlistId) }
                }
            }.getOrNull()
            if (stats != null) playlistStats[playlistId] = stats
        } finally {
            playlistLoading.remove(playlistId)
        }
    }
}

@Composable
fun SearchContent(
    search: SearchState,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenTrack: (String) -> Unit,
    onDownload: (String) -> Unit,
    onRedownload: (DownloadedSong) -> Unit,
    tasks: List<DownloadManager.Task>,
    songs: List<DownloadedSong>,
    modifier: Modifier = Modifier,
) {
    val query = search.query
    val tab = search.tab
    val searchFailed = stringResource(Res.string.searching_error)

    LaunchedEffect(query, tab, search.reload) {
        val term = query.trim()
        val key = "$term|$tab|${search.reload}"
        if (search.loadedKey == key) return@LaunchedEffect
        if (term.isEmpty()) {
            search.results = SearchUiState.Idle
            search.loadedKey = key
            return@LaunchedEffect
        }
        delay(300)
        search.results = SearchUiState.Loading
        search.results = try {
            loadResults(term, tab)
        } catch (error: Exception) {
            SearchUiState.Error(error.message ?: searchFailed)
        }
        search.loadedKey = key
    }

    val taskFor: (String) -> DownloadManager.Task? = { url ->
        tasks.firstOrNull { it.url == url && it.status != DownloadManager.Status.CANCELED }
    }

    Column(modifier.fillMaxSize()) {
        SearchTabs(selected = tab, onSelect = { search.tab = it })

        when (val current = search.results) {
            SearchUiState.Idle -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(Res.string.search),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }

            SearchUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            is SearchUiState.Error -> ErrorState(
                message = current.message,
                onRetry = { search.reload++ },
            )

            is SearchUiState.Loaded -> SearchResults(
                state = current,
                search = search,
                listState = search.listState,
                tab = tab,
                onSelectTab = { search.tab = it },
                onOpenAlbum = onOpenAlbum,
                onOpenArtist = onOpenArtist,
                onOpenPlaylist = onOpenPlaylist,
                onOpenTrack = onOpenTrack,
                onDownload = onDownload,
                onRedownload = onRedownload,
                songs = songs,
                taskFor = taskFor,
            )
        }
    }
}

private suspend fun loadResults(term: String, tab: SearchTab): SearchUiState.Loaded = withContext(Dispatchers.IO) {
    coroutineScope {
        fun loaded(
            tracks: List<Track> = emptyList(),
            albums: List<SimpleAlbum> = emptyList(),
            artists: List<Artist> = emptyList(),
            playlists: List<SimplePlaylist> = emptyList(),
            top: SearchTopResult? = null,
        ) = SearchUiState.Loaded(tracks, albums, artists, playlists, top)

        when (tab) {
            SearchTab.All -> {
                val tracks = async { SpotifyWebApi.searchTracks(term, 6, 0).items }
                val albums = async { SpotifyWebApi.searchAlbums(term, 6, 0).items }
                val artists = async { SpotifyWebApi.searchArtists(term, 6, 0).items }
                val playlists = async { SpotifyWebApi.searchPlaylists(term, 6, 0).items }
                val top = async {
                    runCatching { SpotifyWebApi.searchTopResults(term).firstOrNull() }.getOrNull()
                }
                loaded(
                    tracks = tracks.await(),
                    albums = albums.await(),
                    artists = artists.await(),
                    playlists = playlists.await(),
                    top = top.await(),
                )
            }

            SearchTab.Tracks -> loaded(tracks = SpotifyWebApi.searchTracks(term, 40, 0).items)
            SearchTab.Albums -> loaded(albums = SpotifyWebApi.searchAlbums(term, 40, 0).items)
            SearchTab.Artists -> loaded(artists = SpotifyWebApi.searchArtists(term, 40, 0).items)
            SearchTab.Playlists -> loaded(playlists = SpotifyWebApi.searchPlaylists(term, 40, 0).items)
        }
    }
}

@Composable
private fun SearchTabs(selected: SearchTab, onSelect: (SearchTab) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        SearchTab.entries.forEach { entry ->
            val active = entry == selected
            Column(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .padding(end = 22.dp)
                    .clickable { onSelect(entry) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(entry.label),
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent),
                )
            }
        }
    }
}

@Composable
private fun SearchResults(
    state: SearchUiState.Loaded,
    search: SearchState,
    listState: LazyListState,
    tab: SearchTab,
    onSelectTab: (SearchTab) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenTrack: (String) -> Unit,
    onDownload: (String) -> Unit,
    onRedownload: (DownloadedSong) -> Unit,
    songs: List<DownloadedSong>,
    taskFor: (String) -> DownloadManager.Task?,
) {
    val total = state.tracks.size + state.albums.size + state.artists.size + state.playlists.size
    if (total == 0) {
        EmptyState(stringResource(Res.string.searcher_page_no_results))
        return
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        state.top?.let { top ->
            if (tab == SearchTab.All) {
                item { SectionHeader(stringResource(Res.string.top_result)) }
                item {
                    TopResultCard(
                        result = top,
                        onOpenAlbum = onOpenAlbum,
                        onOpenArtist = onOpenArtist,
                        onOpenPlaylist = onOpenPlaylist,
                        onOpenTrack = onOpenTrack,
                    )
                }
            }
        }

        if (state.tracks.isNotEmpty()) {
            item {
                SectionHeader(
                    title = stringResource(Res.string.tracks),
                    action = if (tab == SearchTab.All) stringResource(Res.string.show_all) else null,
                    onAction = { onSelectTab(SearchTab.Tracks) },
                )
            }
            items(state.tracks, key = { "track-${it.id}" }) { track ->
                val url = track.externalUrls.spotify ?: spotifyTrackUrl(track.id)
                TrackRow(
                    title = track.name,
                    artists = track.artists.joinToString(", ") { it.name },
                    durationMs = track.durationMs,
                    explicit = track.explicit,
                    artworkUrl = track.album.images.firstOrNull()?.url,
                    download = taskFor(url),
                    downloaded = songs.findDownloaded(url),
                    spotifyUrl = url,
                    onRedownload = onRedownload,
                    onOpen = { onOpenTrack(track.id) },
                    onDownload = { onDownload(url) },
                )
            }
        }

        if (state.albums.isNotEmpty()) {
            item {
                SectionHeader(
                    title = stringResource(Res.string.albums),
                    action = if (tab == SearchTab.All) stringResource(Res.string.show_all) else null,
                    onAction = { onSelectTab(SearchTab.Albums) },
                )
            }
            items(state.albums, key = { "album-${it.id}" }) { album ->
                LaunchedEffect(album.id) {
                    delay(300)
                    search.loadAlbumTrackCount(album.id)
                }
                val count = search.albumTrackCounts[album.id] ?: album.totalTracks ?: 0
                CollectionRow(
                    imageUrl = album.images.firstOrNull()?.url,
                    title = album.name,
                    subtitle = listOfNotNull(
                        album.artists.joinToString(", ") { it.name }.ifBlank { null },
                        stringResource(Res.string.album),
                        count.takeIf { it > 0 }?.let {
                            pluralStringResource(Res.plurals.song_count, it, it)
                        },
                    ).joinToString(" · "),
                    onClick = { onOpenAlbum(album.id) },
                )
            }
        }

        if (state.artists.isNotEmpty()) {
            item {
                SectionHeader(
                    title = stringResource(Res.string.artists),
                    action = if (tab == SearchTab.All) stringResource(Res.string.show_all) else null,
                    onAction = { onSelectTab(SearchTab.Artists) },
                )
            }
            items(state.artists, key = { "artist-${it.id}" }) { artist ->
                LaunchedEffect(artist.id) {
                    delay(600)
                    search.loadArtistFollowers(artist.id)
                }
                val followers = search.artistFollowers[artist.id] ?: artist.followers.total ?: 0
                CollectionRow(
                    imageUrl = artist.images.firstOrNull()?.url,
                    title = artist.name,
                    subtitle = listOfNotNull(
                        stringResource(Res.string.artist),
                        followers.takeIf { it > 0 }?.let {
                            "${formatCount(it)} ${stringResource(Res.string.followers).lowercase()}"
                        },
                    ).joinToString(" · "),
                    circular = true,
                    onClick = { onOpenArtist(artist.id) },
                )
            }
        }

        if (state.playlists.isNotEmpty()) {
            item {
                SectionHeader(
                    title = stringResource(Res.string.playlists),
                    action = if (tab == SearchTab.All) stringResource(Res.string.show_all) else null,
                    onAction = { onSelectTab(SearchTab.Playlists) },
                )
            }
            items(state.playlists, key = { "playlist-${it.id}" }) { playlist ->
                LaunchedEffect(playlist.id) {
                    delay(300)
                    search.loadPlaylistStats(playlist.id)
                }
                val stats = search.playlistStats[playlist.id]
                val songs = stats?.songCount?.takeIf { it > 0 } ?: playlist.tracks.total
                val followers = stats?.followers ?: 0
                CollectionRow(
                    imageUrl = playlist.images.firstOrNull()?.url,
                    title = playlist.name,
                    subtitle = listOfNotNull(
                        playlist.owner?.displayName.orEmpty().ifBlank { null },
                        songs.takeIf { it > 0 }?.let {
                            pluralStringResource(Res.plurals.song_count, it, it)
                        },
                        followers.takeIf { it > 0 }?.let {
                            "${formatCount(it)} ${stringResource(Res.string.followers).lowercase()}"
                        },
                    ).joinToString(" · "),
                    onClick = { onOpenPlaylist(playlist.id) },
                )
            }
        }
    }
    ListScrollbar(listState, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun TopResultCard(
    result: SearchTopResult,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenTrack: (String) -> Unit,
) {
    val (imageUrl, type, title, subtitle, open) = when (result) {
        is SearchTopResult.TrackItem -> TopResult(
            result.item.album.images.firstOrNull()?.url,
            stringResource(Res.string.track),
            result.item.name,
            result.item.artists.joinToString(", ") { it.name },
        ) { onOpenTrack(result.item.id) }

        is SearchTopResult.AlbumItem -> TopResult(
            result.item.images.firstOrNull()?.url,
            stringResource(Res.string.album),
            result.item.name,
            result.item.artists.joinToString(", ") { it.name },
        ) { onOpenAlbum(result.item.id) }

        is SearchTopResult.ArtistItem -> TopResult(
            result.item.images.firstOrNull()?.url,
            stringResource(Res.string.artist),
            result.item.name,
            stringResource(Res.string.artist),
        ) { onOpenArtist(result.item.id) }

        is SearchTopResult.PlaylistItem -> TopResult(
            result.item.images.firstOrNull()?.url,
            stringResource(Res.string.playlist),
            result.item.name,
            result.item.owner?.displayName.orEmpty(),
        ) { onOpenPlaylist(result.item.id) }
    }

    Row(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .clickable(onClick = open)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = imageUrl, modifier = Modifier.size(96.dp), shape = MaterialTheme.shapes.large)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(
                type.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private data class TopResult(
    val imageUrl: String?,
    val type: String,
    val title: String,
    val subtitle: String,
    val open: () -> Unit,
)

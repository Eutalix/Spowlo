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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.HomeCard
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.HomeCardType
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.HomeShelf
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyAccountException
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserApi
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserSession
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.UserPlaylist
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LikedSongsBrush = Brush.linearGradient(listOf(Color(0xFF7C5CFF), Color(0xFF4A1FD6)))
private const val INITIAL_SHELF_COUNT = 4
private const val SHELF_PAGE_SIZE = 4

private sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data object SignedOut : LibraryUiState
    data class Error(val message: String) : LibraryUiState
    data class Ready(
        val profile: UserProfile,
        val likedCount: Int,
        val playlists: List<UserPlaylist>,
        val shelves: List<HomeShelf>,
    ) : LibraryUiState
}

@Composable
fun LibraryPage(
    onOpenPlaylist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenTrack: (String) -> Unit,
    onOpenLikedSongs: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var state by remember { mutableStateOf<LibraryUiState>(LibraryUiState.Loading) }
    var reload by remember { mutableIntStateOf(0) }
    var showConnect by remember { mutableStateOf(false) }
    var showSignOut by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val libraryError = stringResource(Res.string.library_error)

    LaunchedEffect(reload) {
        state = LibraryUiState.Loading
        state = try {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    val profile = SpotifyUserApi.profile()
                    val liked = async { runCatching { SpotifyUserApi.likedCount() }.getOrDefault(0) }
                    val playlists = async { runCatching { SpotifyUserApi.playlists() }.getOrDefault(emptyList()) }
                    val shelves = async { runCatching { SpotifyUserApi.home() }.getOrDefault(emptyList()) }
                    LibraryUiState.Ready(profile, liked.await(), playlists.await(), shelves.await())
                }
            }
        } catch (error: SpotifyAccountException) {
            LibraryUiState.SignedOut
        } catch (error: Exception) {
            LibraryUiState.Error(error.message ?: libraryError)
        }
    }

    when (val current = state) {
        LibraryUiState.Loading -> LoadingState()
        LibraryUiState.SignedOut -> SignedOutLibrary(
            onConnect = { showConnect = true },
            onOpenSettings = onOpenSettings,
        )
        is LibraryUiState.Error -> ErrorState(current.message, onRetry = { reload++ })
        is LibraryUiState.Ready -> LibraryContent(
            state = current,
            onOpenPlaylist = onOpenPlaylist,
            onOpenAlbum = onOpenAlbum,
            onOpenArtist = onOpenArtist,
            onOpenTrack = onOpenTrack,
            onOpenLikedSongs = onOpenLikedSongs,
            onSignOut = { showSignOut = true },
        )
    }

    if (showConnect) {
        SpotifyConnectDialog(
            onDismiss = { showConnect = false },
            onConnected = {
                showConnect = false
                reload++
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
                scope.launch {
                    SpotifyUserSession.signOut()
                    reload++
                }
            },
        )
    }
}

@Composable
private fun SignedOutLibrary(onConnect: () -> Unit, onOpenSettings: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                Icons.Filled.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(42.dp),
            )
            Text(stringResource(Res.string.your_library), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(Res.string.library_sign_in_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onConnect) { Text(stringResource(Res.string.sign_in_with_spotify)) }
            TextButton(onClick = onOpenSettings) { Text(stringResource(Res.string.paste_cookie_manually)) }
        }
    }
}

@Composable
private fun LibraryContent(
    state: LibraryUiState.Ready,
    onOpenPlaylist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenTrack: (String) -> Unit,
    onOpenLikedSongs: () -> Unit,
    onSignOut: () -> Unit,
) {
    val shelves = rememberLibraryShelves(state)
    var visibleShelfCount by rememberSaveable { mutableStateOf(INITIAL_SHELF_COUNT) }
    val visibleShelves = if (visibleShelfCount >= shelves.size) shelves else shelves.take(visibleShelfCount)

    val openCard: (HomeCard) -> Unit = { card ->
        when (card.type) {
            HomeCardType.PLAYLIST -> onOpenPlaylist(card.id)
            HomeCardType.ALBUM -> onOpenAlbum(card.id)
            HomeCardType.ARTIST -> onOpenArtist(card.id)
            HomeCardType.TRACK -> onOpenTrack(card.id)
        }
    }

    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "account") { AccountHeader(state.profile, onSignOut) }
        item(key = "liked") { LikedSongsRow(state.likedCount, onOpenLikedSongs) }

        if (shelves.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = stringResource(Res.string.no_playlists_yet),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                )
            }
        }

        items(visibleShelves, key = { "shelf-${it.id}" }) { shelf ->
            ShelfSection(
                shelf = shelf,
                profileName = state.profile.name,
                onOpenCard = openCard,
            )
        }

        if (visibleShelves.size < shelves.size) {
            item(key = "shelf-more") {
                LaunchedEffect(visibleShelves.size) { visibleShelfCount += SHELF_PAGE_SIZE }
            }
        }
    }
    ListScrollbar(listState, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun rememberLibraryShelves(state: LibraryUiState.Ready): List<HomeShelf> {
    val ownPlaylistIds = remember(state.playlists) { state.playlists.mapTo(HashSet()) { it.id } }
    val playlistCards = remember(state.playlists) { state.playlists.map { it.asHomeCard() } }
    val mixes = remember(state.playlists) { state.playlists.filter { it.isSpotifyOwned } }

    val madeForYou = stringResource(Res.string.made_for_you)
    val yourPlaylists = stringResource(Res.string.your_playlists)
    return remember(state.shelves, mixes, playlistCards, ownPlaylistIds, madeForYou, yourPlaylists) {
        val base = buildList {
            addAll(state.shelves)
            if (state.shelves.isEmpty() && mixes.isNotEmpty()) {
                add(HomeShelf(id = "made-for-you", title = madeForYou, cards = mixes.map { it.asHomeCard() }))
            }
        }
        if (playlistCards.isEmpty()) {
            base
        } else {
            buildList {
                add(HomeShelf(id = "library-playlists", title = yourPlaylists, cards = playlistCards))
                addAll(base.filterNot { it.isOwnPlaylistsShelf(ownPlaylistIds) })
            }
        }
    }
}

private fun HomeShelf.isOwnPlaylistsShelf(ownPlaylistIds: Set<String>): Boolean =
    cards.isNotEmpty() && cards.all { it.type == HomeCardType.PLAYLIST && it.id in ownPlaylistIds }

private fun UserPlaylist.asHomeCard() = HomeCard(
    id = id,
    type = HomeCardType.PLAYLIST,
    title = name,
    subtitle = owner,
    imageUrl = imageUrl,
)

@Composable
private fun ShelfSection(
    shelf: HomeShelf,
    profileName: String,
    onOpenCard: (HomeCard) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = shelf.title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp),
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp),
        )
        val cardWidth = rememberShelfCardWidth()
        ShelfRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            spacedBy = 12.dp,
        ) {
            items(shelf.cards, key = { "${it.type}-${it.id}" }) { card ->
                HomeCardItem(
                    card = card,
                    profileName = profileName,
                    modifier = Modifier.width(cardWidth),
                    onClick = { onOpenCard(card) },
                )
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun rememberShelfCardWidth(): Dp {
    val window = LocalWindowInfo.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val widthDp = with(density) { window.containerSize.width.toDp() }
    return (widthDp * 0.38f).coerceIn(124.dp, 172.dp)
}

@Composable
private fun HomeCardItem(
    card: HomeCard,
    profileName: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = if (card.type == HomeCardType.ARTIST) CircleShape else RoundedCornerShape(10.dp)
    val subtitle = card.subtitle.takeUnless { it == profileName }.orEmpty()

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(bottom = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Artwork(url = card.imageUrl.ifBlank { null }, shape = shape, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = card.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AccountHeader(profile: UserProfile, onSignOut: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (profile.imageUrl.isNotEmpty()) {
                Artwork(url = profile.imageUrl, shape = CircleShape, modifier = Modifier.fillMaxSize())
            } else {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = profile.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSignOut) {
            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = stringResource(Res.string.sign_out))
        }
    }
}

@Composable
private fun LikedSongsRow(count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(LikedSongsBrush),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Favorite,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.liked_songs),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = pluralStringResource(Res.plurals.song_count, count, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

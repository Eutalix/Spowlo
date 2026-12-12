package com.bobbyesp.desktop

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.bobbyesp.core.Log
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserSession
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyWebTransport
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.UserTrack
import com.bobbyesp.spowlo.utils.toSpotifySong
import kotlinx.coroutines.launch

private val navigator = Navigator()

fun main() {
    DesktopConfig.ensure()
    installCoreStorage()
    Log.debugEnabled = System.getenv("SPOWLO_DEBUG") == "1"
    SpotifyWebTransport.impl = OkHttpSpotifyTransport
    SpotifyUserSession.platform = DesktopSpotifySession
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context).components { add(OkHttpNetworkFetcherFactory()) }.build()
    }

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Spowlo",
            icon = painterResource("icon.png"),
            state = rememberWindowState(width = 1280.dp, height = 820.dp),
            onPreviewKeyEvent = { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) navigator.back() else false
            },
        ) {
            SpowloApp(navigator)
        }
    }
}

@Composable
fun SpowloApp(navigator: Navigator) {
    val runtime = remember { SpotDLRuntime() }
    val manager = remember { DownloadManager(runtime) }
    val tasks by manager.tasks.collectAsState()
    val library by LibraryStore.songs.collectAsState()
    var runtimeStatus by remember { mutableStateOf(runtime.status()) }
    var setupRunning by remember { mutableStateOf(false) }
    var setupLog by remember { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val search = remember { SearchState() }
    val settings by SettingsStore.state.collectAsState()
    val railFraction by animateFloatAsState(
        targetValue = if (navigator.current.isDetailPage) 0f else 1f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "rail",
    )

    val startSetup: () -> Unit = {
        if (!setupRunning) {
            setupRunning = true
            setupLog = ""
            Thread {
                val result = runCatching {
                    kotlinx.coroutines.runBlocking {
                        runtime.setup { line ->
                            setupLog = (setupLog + line + "\n").takeLast(20_000)
                        }
                    }
                }
                if (result.isSuccess) {
                    SettingsStore.update { it.copy(lastDependencyUpdate = System.currentTimeMillis()) }
                } else {
                    setupLog = (setupLog + "\nSetup failed: ${result.exceptionOrNull()?.message}").takeLast(20_000)
                }
                runtimeStatus = runtime.status()
                setupRunning = false
            }.start()
        }
    }

    val onDownload: (String) -> Unit = { url ->
        val id = manager.enqueue(url)
        scope.launch {
            snackbar.showSnackbar(if (id != null) "Added to the download queue" else "This link is not supported")
        }
    }

    val onDownloadMany: (List<UserTrack>) -> Unit = { tracks ->
        val id = manager.enqueueCollection("Liked Songs", tracks.map { it.toSpotifySong() })
        scope.launch {
            snackbar.showSnackbar(
                if (id != null) "Added ${tracks.size} songs to the download queue"
                else "Nothing to download"
            )
        }
    }

    LaunchedEffect(runtimeStatus.ready) {
        if (runtimeStatus.ready && !setupRunning && SettingsStore.value.dependencyUpdateDue()) {
            startSetup()
        }
    }

    SpowloTheme(
        dark = when (settings.themeMode) {
            "light" -> false
            "dark" -> true
            else -> isSystemInDarkTheme()
        },
    ) {
        Surface(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize()) {
                if (railFraction > 0f) {
                    Box(
                        Modifier
                            .width(80.dp * railFraction)
                            .fillMaxHeight()
                            .clipToBounds()
                            .graphicsLayer { alpha = railFraction },
                    ) {
                        Box(Modifier.width(80.dp).fillMaxHeight()) {
                            AppRail(navigator = navigator)
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        if (!runtimeStatus.ready && navigator.current != Screen.Settings) {
                            RuntimeBanner(
                                status = runtimeStatus,
                                running = setupRunning,
                                log = setupLog,
                                onSetup = startSetup,
                            )
                        }

                        Box(Modifier.weight(1f)) {
                            when (val screen = navigator.current) {
                                Screen.Download -> Box(Modifier.fillMaxSize().padding(20.dp)) {
                                    DownloadPage(
                                        runtimeReady = runtimeStatus.ready,
                                        onEnqueue = onDownload,
                                        tasks = tasks,
                                        songs = library,
                                        onOpenQueue = { navigator.select(Screen.Queue) },
                                        onOpenTrack = { navigator.open(Screen.Track(it)) },
                                        onSearch = { navigator.select(Screen.Search) },
                                    )
                                }

                                Screen.Search -> SearchPage(
                                    search = search,
                                    onOpenAlbum = { navigator.open(Screen.Album(it)) },
                                    onOpenArtist = { navigator.open(Screen.Artist(it)) },
                                    onOpenPlaylist = { navigator.open(Screen.Playlist(it)) },
                                    onOpenTrack = { navigator.open(Screen.Track(it)) },
                                    onDownload = onDownload,
                                    tasks = tasks,
                                )

                                Screen.Library -> LibraryPage(
                                    onOpenPlaylist = { navigator.open(Screen.Playlist(it)) },
                                    onOpenAlbum = { navigator.open(Screen.Album(it)) },
                                    onOpenArtist = { navigator.open(Screen.Artist(it)) },
                                    onOpenTrack = { navigator.open(Screen.Track(it)) },
                                    onOpenLikedSongs = { navigator.open(Screen.LikedSongs) },
                                    onOpenSettings = { navigator.select(Screen.Settings) },
                                )

                                Screen.LikedSongs -> LikedSongsPage(
                                    onBack = { navigator.back() },
                                    onOpenTrack = { navigator.open(Screen.Track(it)) },
                                    onDownload = onDownload,
                                    onDownloadMany = onDownloadMany,
                                    tasks = tasks,
                                )

                                Screen.Queue -> Box(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
                                    DownloadsPage(
                                        tasks = tasks,
                                        songs = library,
                                        onCancel = manager::cancel,
                                        onRestart = manager::restart,
                                        onRedownload = { manager.enqueueRedownload(it) },
                                        onUpdateMetadata = { manager.enqueueMetadataUpdate(it) },
                                        onOpenCookies = { navigator.select(Screen.Settings) },
                                        onMessage = { message -> scope.launch { snackbar.showSnackbar(message) } },
                                    )
                                }

                                Screen.Settings -> Box(Modifier.fillMaxSize().padding(20.dp)) {
                                    SettingsPage(status = runtimeStatus, updating = setupRunning, onSetup = startSetup)
                                }

                                is Screen.Album -> AlbumScreen(
                                    id = screen.id,
                                    onBack = { navigator.back() },
                                    onOpenArtist = { navigator.open(Screen.Artist(it)) },
                                    onOpenTrack = { navigator.open(Screen.Track(it)) },
                                    onDownload = onDownload,
                                    tasks = tasks,
                                )

                                is Screen.Playlist -> PlaylistScreen(
                                    id = screen.id,
                                    onBack = { navigator.back() },
                                    onOpenTrack = { navigator.open(Screen.Track(it)) },
                                    onDownload = onDownload,
                                    tasks = tasks,
                                )

                                is Screen.Artist -> ArtistScreen(
                                    id = screen.id,
                                    onBack = { navigator.back() },
                                    onOpenAlbum = { navigator.open(Screen.Album(it)) },
                                    onOpenTrack = { navigator.open(Screen.Track(it)) },
                                    onDownload = onDownload,
                                    tasks = tasks,
                                )

                                is Screen.Track -> TrackScreen(
                                    id = screen.id,
                                    onBack = { navigator.back() },
                                    onOpenAlbum = { navigator.open(Screen.Album(it)) },
                                    onOpenArtist = { navigator.open(Screen.Artist(it)) },
                                    onDownload = onDownload,
                                    tasks = tasks,
                                )
                            }
                        }
                    }

                    SnackbarHost(
                        hostState = snackbar,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppRail(navigator: Navigator) {
    NavigationRail(
        header = {
            Image(
                painter = painterResource("icon.png"),
                contentDescription = "Spowlo",
                modifier = Modifier.padding(vertical = 10.dp).size(44.dp),
            )
        },
    ) {
        Spacer(Modifier.padding(top = 4.dp))
        RailItem(
            selected = navigator.root == Screen.Download,
            onClick = { navigator.select(Screen.Download) },
            icon = { Icon(Icons.Default.Download, contentDescription = null) },
            label = "Download",
        )
        RailItem(
            selected = navigator.root == Screen.Search,
            onClick = { navigator.select(Screen.Search) },
            icon = { Icon(Icons.Default.Search, contentDescription = null) },
            label = "Search",
        )
        RailItem(
            selected = navigator.root == Screen.Library,
            onClick = { navigator.select(Screen.Library) },
            icon = { Icon(Icons.Default.LibraryMusic, contentDescription = null) },
            label = "Library",
        )
        RailItem(
            selected = navigator.root == Screen.Queue,
            onClick = { navigator.select(Screen.Queue) },
            icon = { Icon(Icons.Filled.DownloadForOffline, contentDescription = null) },
            label = "Downloads",
        )
        RailItem(
            selected = navigator.root == Screen.Settings,
            onClick = { navigator.select(Screen.Settings) },
            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
            label = "Settings",
        )
    }
}

@Composable
private fun RailItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    label: String,
) {
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = icon,
        label = { Text(label) },
    )
}

@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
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
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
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
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.bobbyesp.core.Log
import com.bobbyesp.desktop.setup.Prereq
import com.bobbyesp.desktop.setup.openPrerequisiteInstaller
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserSession
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyWebTransport
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.UserTrack
import com.bobbyesp.spowlo.utils.UrlValidator
import com.bobbyesp.spowlo.utils.toSpotifySong
import java.awt.datatransfer.DataFlavor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val navigator = Navigator()

fun main(args: Array<String>) {
    DesktopConfig.ensure()
    installCoreStorage()
    Log.debugEnabled = System.getenv("SPOWLO_DEBUG") == "1"
    SpotifyWebTransport.impl = OkHttpSpotifyTransport
    SpotifyUserSession.platform = DesktopSpotifySession
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context).components { add(OkHttpNetworkFetcherFactory()) }.build()
    }

    val instance = SingleInstance()
    if (!instance.start(args)) return

    application {
        val windowTitle = stringResource(Res.string.app_name)
        val windowIcon = painterResource("icon.png")
        val windowState = rememberWindowState(width = 1280.dp, height = 820.dp)
        val settings by SettingsStore.state.collectAsState()
        val onPreviewKeyEvent: (KeyEvent) -> Boolean = { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) navigator.back() else false
        }
        val content: @Composable (androidx.compose.ui.awt.ComposeWindow) -> Unit = { composeWindow ->
            SpowloApp(
                navigator = navigator,
                instance = instance,
                onFocusWindow = {
                    composeWindow.toFront()
                    composeWindow.requestFocus()
                },
            )
        }
        SpowloTheme(
            dark = when (settings.themeMode) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            },
            seedColor = settings.seedColor,
            paletteStyle = settings.paletteStyle,
        ) {
            if (DesktopConfig.isWindows) {
                ChromeWindow(
                    onCloseRequest = ::exitApplication,
                    title = windowTitle,
                    icon = windowIcon,
                    state = windowState,
                    minSize = DpSize(960.dp, 640.dp),
                    onPreviewKeyEvent = onPreviewKeyEvent,
                    content = content,
                )
            } else {
                Window(
                    onCloseRequest = ::exitApplication,
                    title = windowTitle,
                    icon = windowIcon,
                    state = windowState,
                    onPreviewKeyEvent = onPreviewKeyEvent,
                ) { content(window) }
            }
        }
    }
}

@Composable
private fun SpowloApp(
    navigator: Navigator,
    instance: SingleInstance,
    onFocusWindow: () -> Unit,
) {
    val runtime = remember { SpotDLRuntime() }
    val manager = remember { DownloadManager(runtime) }
    val tasks by manager.tasks.collectAsState()
    val library by LibraryStore.songs.collectAsState()
    var runtimeStatus by remember { mutableStateOf(runtime.status()) }
    var setupRunning by remember { mutableStateOf(false) }
    var installingPrereqs by remember { mutableStateOf(false) }
    var missingPrereqs by remember { mutableStateOf(emptySet<Prereq>()) }
    var setupError by remember { mutableStateOf<String?>(null) }
    var setupLog by remember { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val search = remember { SearchState() }
    val settings by SettingsStore.state.collectAsState()
    val songs = remember(library, settings.downloadDir) { library.inRoot(File(settings.downloadDir)) }

    fun detectMissingPrereqs(): Set<Prereq> = buildSet {
        if (runtime.systemPythonFile() == null) add(Prereq.Python)
        if (runtime.systemFfmpegFile() == null) add(Prereq.Ffmpeg)
    }

    LaunchedEffect(settings.downloadDir) {
        val root = File(settings.downloadDir)
        delay(500)
        if (root.isDirectory) {
            withContext(Dispatchers.IO) { runCatching { LibraryImporter.importExistingFiles(root) } }
        }
        withContext(Dispatchers.IO) { runCatching { LibraryImporter.pruneArtworkCache() } }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { BrowserProfiles.pruneCaches() } }
    }

    LaunchedEffect(runtimeStatus) {
        missingPrereqs = withContext(Dispatchers.IO) { detectMissingPrereqs() }
    }

    val railFraction by animateFloatAsState(
        targetValue = if (navigator.current.isDetailPage) 0f else 1f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "rail",
    )

    fun runVenvSetup() {
        if (setupRunning) return
        setupRunning = true
        setupLog = ""
        setupError = null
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
                setupLog = (setupLog + "\n" + desktopString(Res.string.setup_failed) +
                    ": ${result.exceptionOrNull()?.message}").takeLast(20_000)
            }
            runtimeStatus = runtime.status()
            missingPrereqs = detectMissingPrereqs()
            setupRunning = false
        }.start()
    }

    fun prerequisiteFailure(missing: Set<Prereq>): String = when {
        missing.size > 1 -> desktopString(Res.string.runtime_install_failed_both)
        missing.first() == Prereq.Python -> desktopString(Res.string.runtime_install_failed_python)
        else -> desktopString(Res.string.runtime_install_failed_ffmpeg)
    }

    fun installPrereqs(missing: Set<Prereq>) {
        installingPrereqs = true
        setupError = null
        setupLog = ""
        val process = runCatching { openPrerequisiteInstaller(missing.toList()) }.getOrElse { error ->
            installingPrereqs = false
            setupError = desktopString(Res.string.runtime_install_open_failed, error.message ?: error.toString())
            return
        }
        scope.launch {
            while (true) {
                delay(1_200)
                val still = withContext(Dispatchers.IO) { detectMissingPrereqs() }
                missingPrereqs = still
                if (still.isEmpty()) break
                if (!process.isAlive) {
                    installingPrereqs = false
                    setupError = prerequisiteFailure(still)
                    return@launch
                }
            }
            installingPrereqs = false
            runVenvSetup()
        }
    }

    val startSetup: () -> Unit = {
        if (!setupRunning && !installingPrereqs) {
            setupError = null
            val missing = detectMissingPrereqs()
            missingPrereqs = missing
            if (DesktopConfig.isWindows && missing.isNotEmpty()) {
                installPrereqs(missing)
            } else {
                runVenvSetup()
            }
        }
    }

    val addedToQueue = stringResource(Res.string.download_started_msg)
    val songsAddedTemplate = stringResource(Res.string.songs_added_to_queue)
    val nothingToDownload = stringResource(Res.string.collection_empty)
    val unsupportedLink = stringResource(Res.string.unsupported_link)

    val onDownload: (String) -> Unit = { url ->
        val id = manager.enqueue(url)
        scope.launch {
            snackbar.showSnackbar(if (id != null) addedToQueue else unsupportedLink)
        }
    }

    val onLink: (String) -> Unit = { text ->
        val link = UrlValidator.parseSpotifyLink(text)
        if (link != null) {
            if (link.type == "artist") {
                navigator.open(Screen.Artist(link.id))
            } else {
                search.input = "https://open.spotify.com/${link.type}/${link.id}"
                search.query = ""
                search.active = false
                navigator.select(Screen.Download)
            }
        } else if (text.isNotBlank()) {
            search.input = text.trim()
            search.query = ""
            search.active = false
            navigator.select(Screen.Download)
        }
    }

    LaunchedEffect(instance) {
        for (message in instance.messages) {
            when (message) {
                is InstanceMessage.Open -> {
                    onFocusWindow()
                    onLink(message.value)
                }

                InstanceMessage.Focus -> onFocusWindow()
            }
        }
    }

    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val text = event.text() ?: return false
                onLink(text)
                return true
            }
        }
    }

    val onOpenLink: (String) -> Unit = { url ->
        val link = UrlValidator.parseSpotifyLink(url)
        if (link == null) {
            openExternal(url)
        } else {
            when (link.type) {
                "track" -> navigator.open(Screen.Track(link.id))
                "album" -> navigator.open(Screen.Album(link.id))
                "playlist" -> navigator.open(Screen.Playlist(link.id))
                "artist" -> navigator.open(Screen.Artist(link.id))
                else -> openExternal(url)
            }
        }
    }

    val onDownloadSongs: (String, List<com.bobbyesp.library.domain.model.SpotifySong>, String) -> Unit =
        { name, songs, sourceUrl ->
            val id = manager.enqueueCollection(name, songs, sourceUrl)
            scope.launch {
                snackbar.showSnackbar(
                    if (id != null) songsAddedTemplate.format(songs.size)
                    else nothingToDownload
                )
            }
        }

    LaunchedEffect(runtimeStatus.ready) {
        if (!runtimeStatus.ready || setupRunning) return@LaunchedEffect
        if (SettingsStore.value.dependencyUpdateDue()) {
            startSetup()
            return@LaunchedEffect
        }
        if (runtime.needsTrim()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    runtime.trimIfNeeded { line ->
                        setupLog = (setupLog + line + "\n").takeLast(20_000)
                    }
                }.onFailure {
                    setupLog = (setupLog + "\nRuntime trim failed: ${it.message}").takeLast(20_000)
                }
            }
        }
    }

    Surface(
        Modifier
            .fillMaxSize()
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event -> event.text() != null },
                target = dropTarget,
            ),
    ) {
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
                        AppRail(
                            navigator = navigator,
                            onHome = {
                                search.input = ""
                                search.query = ""
                                search.active = false
                                navigator.select(Screen.Download)
                            },
                        )
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    if (!runtimeStatus.ready && navigator.current != Screen.Settings) {
                        Box(Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp)) {
                            RuntimeBanner(
                                status = runtimeStatus,
                                missing = missingPrereqs,
                                running = setupRunning,
                                installing = installingPrereqs,
                                error = setupError,
                                log = setupLog,
                                onSetup = startSetup,
                            )
                        }
                    }

                    Box(Modifier.weight(1f)) {
                        when (val screen = navigator.current) {
                            Screen.Download -> Box(Modifier.fillMaxSize()) {
                                DownloadPage(
                                    runtimeReady = runtimeStatus.ready,
                                    search = search,
                                    onEnqueue = onDownload,
                                    onCancel = manager::cancel,
                                    onRedownload = { manager.enqueueRedownload(it) },
                                    tasks = tasks,
                                    songs = songs,
                                    onOpenQueue = { navigator.select(Screen.Queue) },
                                    onOpenLink = onOpenLink,
                                    onOpenAlbum = { navigator.open(Screen.Album(it)) },
                                    onOpenArtist = { navigator.open(Screen.Artist(it)) },
                                    onOpenPlaylist = { navigator.open(Screen.Playlist(it)) },
                                    onOpenTrack = { navigator.open(Screen.Track(it)) },
                                )
                            }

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
                                onDownloadSongs = onDownloadSongs,
                                onRedownload = { manager.enqueueRedownload(it) },
                                tasks = tasks,
                                songs = songs,
                            )

                            Screen.Queue -> Box(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
                                DownloadsPage(
                                    tasks = tasks,
                                    songs = songs,
                                    onCancel = manager::cancel,
                                    onRestart = manager::restart,
                                    onRedownload = { manager.enqueueRedownload(it) },
                                    onUpdateMetadata = { manager.enqueueMetadataUpdate(it) },
                                    onOpenCookies = { navigator.select(Screen.Settings) },
                                    onMessage = { message -> scope.launch { snackbar.showSnackbar(message) } },
                                )
                            }

                            Screen.Settings -> Box(Modifier.fillMaxSize().padding(20.dp)) {
                                SettingsPage(
                                    status = runtimeStatus,
                                    updating = setupRunning,
                                    onSetup = startSetup,
                                    onOpenAbout = { navigator.open(Screen.About) },
                                )
                            }

                            Screen.About -> AboutPage(
                                status = runtimeStatus,
                                onBack = { navigator.back() },
                            )

                            is Screen.Album -> AlbumScreen(
                                id = screen.id,
                                onBack = { navigator.back() },
                                onOpenArtist = { navigator.open(Screen.Artist(it)) },
                                onOpenTrack = { navigator.open(Screen.Track(it)) },
                                onDownload = onDownload,
                                onDownloadSongs = onDownloadSongs,
                                onCancel = manager::cancel,
                                onRedownload = { manager.enqueueRedownload(it) },
                                songs = songs,
                                tasks = tasks,
                            )

                            is Screen.Playlist -> PlaylistScreen(
                                id = screen.id,
                                onBack = { navigator.back() },
                                onOpenTrack = { navigator.open(Screen.Track(it)) },
                                onDownload = onDownload,
                                onDownloadSongs = onDownloadSongs,
                                onCancel = manager::cancel,
                                onRedownload = { manager.enqueueRedownload(it) },
                                songs = songs,
                                tasks = tasks,
                            )

                            is Screen.Artist -> ArtistScreen(
                                id = screen.id,
                                onBack = { navigator.back() },
                                onOpenAlbum = { navigator.open(Screen.Album(it)) },
                                onOpenTrack = { navigator.open(Screen.Track(it)) },
                                onDownload = onDownload,
                                onDownloadSongs = onDownloadSongs,
                                onCancel = manager::cancel,
                                onRedownload = { manager.enqueueRedownload(it) },
                                songs = songs,
                                tasks = tasks,
                            )

                            is Screen.Track -> TrackScreen(
                                id = screen.id,
                                onBack = { navigator.back() },
                                onOpenAlbum = { navigator.open(Screen.Album(it)) },
                                onOpenArtist = { navigator.open(Screen.Artist(it)) },
                                onDownload = onDownload,
                                onCancel = manager::cancel,
                                onRedownload = { manager.enqueueRedownload(it) },
                                songs = songs,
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

@Composable
private fun AppRail(navigator: Navigator, onHome: () -> Unit) {
    NavigationRail(
        header = {
            Image(
                painter = painterResource("icon.png"),
                contentDescription = stringResource(Res.string.app_name),
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .size(44.dp)
                    .clickable(onClick = onHome),
            )
        },
    ) {
        Spacer(Modifier.padding(top = 4.dp))
        RailItem(
            selected = navigator.root == Screen.Download,
            onClick = onHome,
            icon = { Icon(Icons.Default.Home, contentDescription = null) },
            label = stringResource(Res.string.home),
        )
        RailItem(
            selected = navigator.root == Screen.Library,
            onClick = { navigator.select(Screen.Library) },
            icon = { Icon(Icons.Default.LibraryMusic, contentDescription = null) },
            label = stringResource(Res.string.library),
        )
        RailItem(
            selected = navigator.root == Screen.Queue,
            onClick = { navigator.select(Screen.Queue) },
            icon = { Icon(Icons.Filled.DownloadForOffline, contentDescription = null) },
            label = stringResource(Res.string.downloads),
        )
        RailItem(
            selected = navigator.root == Screen.Settings,
            onClick = { navigator.select(Screen.Settings) },
            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
            label = stringResource(Res.string.settings),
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

private fun DragAndDropEvent.text(): String? {
    val transferable = awtTransferable
    if (!transferable.isDataFlavorSupported(DataFlavor.stringFlavor)) return null
    return runCatching { transferable.getTransferData(DataFlavor.stringFlavor) as? String }.getOrNull()
}

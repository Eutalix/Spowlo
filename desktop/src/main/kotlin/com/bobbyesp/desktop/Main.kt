package com.bobbyesp.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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

enum class Page { Download, Queue, Settings }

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
            state = rememberWindowState(width = 1180.dp, height = 780.dp),
        ) {
            SpowloApp()
        }
    }
}

@Composable
fun SpowloApp() {
    val runtime = remember { SpotDLRuntime() }
    val manager = remember { DownloadManager(runtime) }
    var page by remember { mutableStateOf(Page.Download) }
    var runtimeStatus by remember { mutableStateOf(runtime.status()) }
    var setupRunning by remember { mutableStateOf(false) }
    var setupLog by remember { mutableStateOf("") }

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
                result.exceptionOrNull()?.let { error ->
                    setupLog = (setupLog + "\nSetup failed: ${error.message}").takeLast(20_000)
                }
                runtimeStatus = runtime.status()
                setupRunning = false
            }.start()
        }
    }

    val dark = isSystemInDarkTheme()

    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail {
                    Spacer(Modifier.padding(top = 8.dp))
                    NavigationRailItem(
                        selected = page == Page.Download,
                        onClick = { page = Page.Download },
                        icon = { Icon(Icons.Default.Download, contentDescription = null) },
                        label = { Text("Download") },
                    )
                    NavigationRailItem(
                        selected = page == Page.Queue,
                        onClick = { page = Page.Queue },
                        icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                        label = { Text("Queue") },
                    )
                    NavigationRailItem(
                        selected = page == Page.Settings,
                        onClick = { page = Page.Settings },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("Settings") },
                    )
                }

                Column(Modifier.fillMaxSize().padding(20.dp)) {
                    RuntimeBanner(
                        status = runtimeStatus,
                        running = setupRunning,
                        log = setupLog,
                        onSetup = startSetup,
                    )

                    Box(Modifier.fillMaxSize()) {
                        when (page) {
                            Page.Download -> DownloadPage(
                                runtimeReady = runtimeStatus.ready,
                                onEnqueue = { url -> manager.enqueue(url) },
                                tasks = manager.tasks.collectAsState().value,
                                onOpenQueue = { page = Page.Queue },
                            )

                            Page.Queue -> QueuePage(
                                tasks = manager.tasks.collectAsState().value,
                                onCancel = manager::cancel,
                                onRetry = manager::retry,
                                onRemove = manager::remove,
                            )

                            Page.Settings -> SettingsPage(
                                status = runtimeStatus,
                                onSetup = startSetup,
                            )
                        }
                    }
                }
            }
        }
    }
}

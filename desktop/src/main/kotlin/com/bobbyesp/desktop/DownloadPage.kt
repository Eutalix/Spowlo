package com.bobbyesp.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.bobbyesp.spowlo.utils.SpotifyLinkPreview
import com.bobbyesp.spowlo.utils.SpotifyMetadataFetcher
import com.bobbyesp.spowlo.utils.UrlValidator
import kotlinx.coroutines.delay
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor

@Composable
fun DownloadPage(
    runtimeReady: Boolean,
    onEnqueue: (String) -> Unit,
    tasks: List<DownloadManager.Task>,
    songs: List<DownloadedSong>,
    onOpenQueue: () -> Unit,
    onOpenTrack: (String) -> Unit,
    onSearch: () -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<SpotifyLinkPreview?>(null) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(url) {
        preview = null
        error = ""
        val normalized = UrlValidator.normalize(url)
        if (!UrlValidator.isDownloadable(normalized)) return@LaunchedEffect
        delay(400)
        val result = SpotifyMetadataFetcher.fetchLinkPreview(normalized)
        if (result == null) error = "Could not load this link." else preview = result
    }

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Download", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Paste a Spotify track, album or playlist link.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onSearch) { Text("Browse Spotify") }
        }
        Spacer(Modifier.height(16.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("https://open.spotify.com/...") },
                trailingIcon = {
                    IconButton(onClick = { pasteFromClipboard()?.let { url = it } }) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Paste")
                    }
                },
            )
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = {
                    onEnqueue(url)
                    url = ""
                    preview = null
                },
                enabled = runtimeReady && UrlValidator.isDownloadable(url) && preview != null,
            ) {
                Icon(Icons.Default.Download, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Download")
            }
        }

        if (error.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = MaterialTheme.colorScheme.error)
        }

        preview?.let {
            Spacer(Modifier.height(16.dp))
            PreviewCard(it)
        }

        val running = tasks.filter {
            it.status == DownloadManager.Status.QUEUED ||
                it.status == DownloadManager.Status.FETCHING ||
                it.status == DownloadManager.Status.DOWNLOADING
        }

        if (running.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            Text("Downloading", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            running.takeLast(3).forEach { task ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(task.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            task.subtitle.ifBlank { task.console.lines().lastOrNull().orEmpty() },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    if (task.progress > 0f) {
                        LinearProgressIndicator(
                            progress = { task.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.width(160.dp),
                        )
                    } else {
                        LinearProgressIndicator(Modifier.width(160.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Recent", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onOpenQueue) { Text("See all") }
        }
        Spacer(Modifier.height(8.dp))
        if (songs.isEmpty() && running.isEmpty()) {
            Text("No downloads yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            songs.take(4).forEach { song ->
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val link = UrlValidator.parseSpotifyLink(song.songUrl)
                            if (link?.type == "track") onOpenTrack(link.id) else onOpenQueue()
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                        if (song.thumbnailUrl.isNotBlank()) {
                            AsyncImage(
                                model = song.thumbnailUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(song.songName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            song.songAuthor.ifBlank { "Unknown artist" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewCard(preview: SpotifyLinkPreview) {
    Card {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (preview.artworkUrl.isNotBlank()) {
                AsyncImage(
                    model = preview.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Spacer(Modifier.size(72.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(preview.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (preview.subtitle.isNotBlank()) {
                    Text(preview.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val meta = buildList {
                    add(preview.type.replaceFirstChar { it.uppercase() })
                    if (preview.songCount > 0) add("${preview.songCount} tracks")
                }.joinToString(" · ")
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun pasteFromClipboard(): String? = runCatching {
    Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
}.getOrNull()

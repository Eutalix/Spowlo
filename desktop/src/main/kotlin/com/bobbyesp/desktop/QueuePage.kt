package com.bobbyesp.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bobbyesp.desktop.DownloadManager.Status
import java.awt.Desktop
import java.io.File

@Composable
fun QueuePage(
    tasks: List<DownloadManager.Task>,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Text("Queue", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        if (tasks.isEmpty()) {
            Text("Nothing queued.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(tasks, key = { it.id }) { task ->
                TaskCard(task, onCancel, onRetry, onRemove)
            }
        }
    }
}

@Composable
private fun TaskCard(
    task: DownloadManager.Task,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var showLog by remember { mutableStateOf(false) }

    Card {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(task.title, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    if (task.subtitle.isNotBlank()) {
                        Text(task.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(statusText(task), style = MaterialTheme.typography.bodySmall, color = statusColor(task))
            }

            if (task.status == Status.DOWNLOADING || task.status == Status.FETCHING) {
                Spacer(Modifier.height(8.dp))
                if (task.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { task.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            if (task.error.isNotBlank() && task.status == Status.ERROR) {
                Spacer(Modifier.height(8.dp))
                Text(task.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            if (task.filePaths.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    task.filePaths.first(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    task.status == Status.QUEUED || task.status == Status.FETCHING || task.status == Status.DOWNLOADING ->
                        TextButton(onClick = { onCancel(task.id) }) { Text("Cancel") }

                    task.status == Status.ERROR || task.status == Status.CANCELED ->
                        TextButton(onClick = { onRetry(task.id) }) { Text("Retry") }
                }
                if (task.filePaths.isNotEmpty()) {
                    TextButton(onClick = { openFolder(File(task.filePaths.first()).parentFile) }) { Text("Open folder") }
                }
                Spacer(Modifier.weight(1f))
                if (task.console.isNotBlank()) {
                    TextButton(onClick = { showLog = !showLog }) {
                        Text(if (showLog) "Hide log" else "Show log")
                    }
                }
                TextButton(onClick = { onRemove(task.id) }) { Text("Remove") }
            }

            if (showLog) {
                Spacer(Modifier.height(8.dp))
                SelectionContainer {
                    Text(
                        task.console,
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
        }
    }
}

private fun statusText(task: DownloadManager.Task): String = when (task.status) {
    Status.QUEUED -> "Queued"
    Status.FETCHING -> "Fetching metadata"
    Status.DOWNLOADING -> if (task.progress > 0f) "${(task.progress * 100).toInt()}%" else "Downloading"
    Status.DONE -> "Done"
    Status.ERROR -> "Failed"
    Status.CANCELED -> "Canceled"
}

@Composable
private fun statusColor(task: DownloadManager.Task) = when (task.status) {
    Status.DONE -> MaterialTheme.colorScheme.primary
    Status.ERROR -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun openFolder(folder: File?) {
    if (folder == null || !folder.exists()) return
    runCatching { Desktop.getDesktop().open(folder) }
}

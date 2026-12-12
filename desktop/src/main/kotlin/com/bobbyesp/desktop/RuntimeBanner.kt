package com.bobbyesp.desktop

import com.bobbyesp.desktop.setup.Prereq
import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun RuntimeBanner(
    status: SpotDLRuntime.Status,
    missing: Set<Prereq>,
    running: Boolean,
    installing: Boolean,
    error: String?,
    log: String,
    onSetup: () -> Unit,
) {
    if (status.ready && !running && !installing) return

    val title = when {
        installing -> when {
            missing == setOf(Prereq.Python) -> stringResource(Res.string.runtime_installing_python)
            missing == setOf(Prereq.Ffmpeg) -> stringResource(Res.string.runtime_installing_ffmpeg)
            else -> stringResource(Res.string.runtime_installing_python_ffmpeg)
        }

        running -> stringResource(Res.string.runtime_setting_up)
        missing.contains(Prereq.Python) && missing.contains(Prereq.Ffmpeg) ->
            stringResource(Res.string.runtime_python_ffmpeg_needed)

        missing.contains(Prereq.Python) -> stringResource(Res.string.runtime_python_needed)
        missing.contains(Prereq.Ffmpeg) -> stringResource(Res.string.runtime_ffmpeg_needed)
        else -> if (status.python != null && status.ffmpeg != null) {
            stringResource(Res.string.runtime_components_needed)
        } else {
            stringResource(Res.string.runtime_needed)
        }
    }
    val detail = when {
        installing -> stringResource(Res.string.runtime_installing_detail)
        running -> status.detail
        missing.contains(Prereq.Python) && missing.contains(Prereq.Ffmpeg) ->
            stringResource(Res.string.runtime_python_ffmpeg_detail)

        missing.contains(Prereq.Python) -> stringResource(Res.string.runtime_python_detail)
        missing.contains(Prereq.Ffmpeg) -> stringResource(Res.string.runtime_ffmpeg_detail)
        else -> status.detail
    }

    Card(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 16.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = onSetup, enabled = !running && !installing) {
                    Text(
                        when {
                            running || installing -> stringResource(Res.string.runtime_working)
                            missing.isNotEmpty() && DesktopConfig.isWindows ->
                                stringResource(Res.string.runtime_install)

                            else -> stringResource(Res.string.set_up)
                        },
                    )
                }
            }
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (log.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                SelectionContainer {
                    Text(
                        log,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .verticalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

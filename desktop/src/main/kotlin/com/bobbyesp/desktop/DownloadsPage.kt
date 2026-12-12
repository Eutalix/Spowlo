package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Deselect
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.bobbyesp.desktop.DownloadManager.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import kotlin.math.roundToInt

enum class LibrarySort(val persistedValue: Int) {
    NEWEST(0), OLDEST(1), TITLE(2), ARTIST(3), DURATION(4), SIZE(5);

    companion object {
        fun fromPersisted(value: Int): LibrarySort = entries.firstOrNull { it.persistedValue == value } ?: NEWEST
    }
}

private data class LibraryFilters(
    val query: String = "",
    val author: String? = null,
    val format: String? = null,
    val missingOnly: Boolean = false,
)

private data class LibrarySection(val dayStart: Long, val songs: List<DownloadedSong>)

private data class LibraryFormat(val name: String, val count: Int)

private data class ArtistEntry(val name: String, val count: Int)

@Composable
fun DownloadsPage(
    tasks: List<DownloadManager.Task>,
    songs: List<DownloadedSong>,
    onCancel: (String) -> Unit,
    onRestart: (String) -> Unit,
    onRedownload: (DownloadedSong) -> Unit,
    onUpdateMetadata: (DownloadedSong) -> Unit,
    onOpenCookies: () -> Unit,
    onMessage: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var author by remember { mutableStateOf<String?>(null) }
    var format by remember { mutableStateOf<String?>(null) }
    var missingOnly by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(LibrarySort.fromPersisted(SettingsStore.value.librarySort)) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showDelete by remember { mutableStateOf(false) }
    var showMissingDelete by remember { mutableStateOf(false) }
    var showRedownload by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<List<Long>>(emptyList()) }
    var redownloadTargets by remember { mutableStateOf<List<DownloadedSong>>(emptyList()) }
    var showArtistPicker by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }
    var hintDismissed by remember { mutableStateOf(SettingsStore.value.notificationHintDismissed) }
    var logSong by remember { mutableStateOf<DownloadedSong?>(null) }
    var logTask by remember { mutableStateOf<DownloadManager.Task?>(null) }

    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val pageFocus = remember { FocusRequester() }

    val sizes by produceState<Map<Long, Long>>(emptyMap(), songs) {
        value = withContext(Dispatchers.IO) {
            songs.associate { it.id to runCatching { it.file.length() }.getOrDefault(0L) }
        }
    }
    val missingIds = remember(sizes) {
        sizes.filterValues { it == 0L }.keys
    }

    val filters = LibraryFilters(query, author, format, missingOnly)
    val tokens = remember(query) { normalizeSearch(query).split(' ').filter { it.isNotBlank() } }
    val visibleSongs = remember(songs, filters, sizes) {
        songs.filter { song ->
            (author == null || song.songAuthor.trim() == author) &&
                (format == null || song.format == format) &&
                (!missingOnly || song.id in missingIds) &&
                (tokens.isEmpty() || tokens.all { normalizeSearch("${song.songName} ${song.songAuthor}").contains(it) })
        }.sortedWith(comparatorFor(sort, sizes))
    }
    val formats = remember(songs) {
        songs.groupingBy { it.format }.eachCount()
            .map { (name, count) -> LibraryFormat(name, count) }
            .sortedBy { it.name }
    }
    val artists = remember(songs) {
        songs.groupingBy { it.songAuthor.trim() }.eachCount()
            .map { (name, count) -> ArtistEntry(name, count) }
            .sortedWith(compareBy<ArtistEntry> { it.name.isEmpty() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
    val groupedByDay = sort == LibrarySort.NEWEST || sort == LibrarySort.OLDEST
    val sections = remember(visibleSongs, sort) {
        if (!groupedByDay) {
            listOf(LibrarySection(0L, visibleSongs))
        } else {
            visibleSongs.groupBy { dayStartOf(it.downloadedAt) }
                .map { (day, daySongs) -> LibrarySection(day, daySongs) }
        }
    }
    val totalBytes = remember(sizes) { sizes.values.sum() }
    val isFiltered = query.isNotBlank() || author != null || format != null || missingOnly
    val hasFilters = author != null || format != null || missingOnly

    val activeTasks = tasks.filter {
        it.status == Status.QUEUED || it.status == Status.FETCHING ||
            it.status == Status.DOWNLOADING || it.status == Status.ERROR || it.status == Status.CANCELED
    }.sortedBy {
        when (it.status) {
            Status.QUEUED, Status.FETCHING, Status.DOWNLOADING -> 0
            Status.ERROR -> 1
            Status.CANCELED -> 2
            Status.DONE -> 3
        }
    }
    val updatingMetadata = tasks.any {
        it.kind == DownloadManager.Kind.METADATA &&
            (it.status == Status.QUEUED || it.status == Status.FETCHING || it.status == Status.DOWNLOADING)
    }

    val visibleIds = visibleSongs.map { it.id }
    val allVisibleSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selected }

    LaunchedEffect(songs) {
        val valid = songs.map { it.id }.toSet()
        selected = selected.intersect(valid)
    }

    val closeSelection = {
        selecting = false
        selected = emptySet()
    }

    LaunchedEffect(selecting) {
        if (selecting) pageFocus.requestFocus()
    }

    val selectedSongs = songs.filter { it.id in selected }

    val importFiles: () -> Unit = {
        if (!isImporting) {
            isImporting = true
            scope.launch {
                val count = runCatching { LibraryImporter.importExistingFiles() }.getOrDefault(0)
                isImporting = false
                onMessage(
                    if (count > 0) desktopPlural(Res.plurals.imported_songs, count, count)
                    else desktopString(Res.string.import_no_new_songs),
                )
            }
        }
    }

    val copy: (String) -> Unit = { value ->
        runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(value), null) }
        onMessage(desktopString(Res.string.copied_to_clipboard))
    }

    val exportSongs: (ExportFormat) -> Unit = { exporterFormat ->
        val target = chooseSaveFile(LibraryExporter.suggestedName(exporterFormat)) ?: null
        if (target != null) {
            scope.launch {
                val written = withContext(Dispatchers.IO) {
                    runCatching { target.writeText(LibraryExporter.build(selectedSongs, exporterFormat)) }.isSuccess
                }
                onMessage(
                    if (written) desktopPlural(Res.plurals.exported_songs, selectedSongs.size, selectedSongs.size)
                    else desktopString(Res.string.export_failed),
                )
            }
        }
    }

    val rowAction: @Composable (DownloadedSong, Boolean) -> Unit = { song, showDivider ->
        val isUpdating = tasks.any {
            it.libraryId == song.id && it.kind == DownloadManager.Kind.METADATA &&
                it.status != Status.DONE && it.status != Status.ERROR && it.status != Status.CANCELED
        }
        DownloadedSongRow(
            song = song,
            fileSize = sizes[song.id] ?: 0L,
            selectionMode = selecting,
            selected = song.id in selected,
            isUpdatingMetadata = isUpdating,
            metadataUpdateEnabled = !updatingMetadata,
            showDivider = showDivider,
            onSelect = {
                if (!selecting) selecting = true
                selected = if (song.id in selected) selected - song.id else selected + song.id
            },
            onPlay = { openPath(song.songPath) },
            onCopyLink = { copy(song.songUrl) },
            onShowLog = { logSong = song },
            onReveal = { showInFolder(song.songPath) },
            onOpenInSpotify = { openExternal(song.songUrl) },
            onDelete = {
                pendingDelete = listOf(song.id)
                showDelete = true
            },
            onRedownload = { onRedownload(song) },
            onUpdateMetadata = { onUpdateMetadata(song) },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .focusRequester(pageFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (selecting && event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    closeSelection()
                    true
                } else {
                    false
                }
            },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            if (selecting) {
                IconButton(onClick = closeSelection) { Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.close)) }
                Text(
                    text = stringResource(Res.string.multiselect_item_count, selected.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = {
                        selected = if (allVisibleSelected) {
                            selected - visibleIds.toSet()
                        } else {
                            selected + visibleIds
                        }
                    },
                    enabled = visibleIds.isNotEmpty(),
                ) {
                    Icon(
                        imageVector = if (allVisibleSelected) Icons.Outlined.Deselect else Icons.Outlined.SelectAll,
                        contentDescription = if (allVisibleSelected) stringResource(Res.string.deselect_all)
                        else stringResource(Res.string.select_all),
                    )
                }
            } else {
                Text(stringResource(Res.string.downloads), style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = importFiles, enabled = !isImporting) {
                    if (isImporting) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.LibraryAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.import_action))
                }
                if (songs.isNotEmpty()) {
                    IconButton(onClick = { selecting = true }) {
                        Icon(Icons.Outlined.Checklist, contentDescription = stringResource(Res.string.multiselect_mode))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        AnimatedVisibility(visible = songs.isNotEmpty() && !selecting) {
            LibrarySearchField(
                query = query,
                onQueryChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (activeTasks.isEmpty() && songs.isEmpty()) {
                    item {
                        EmptyDownloadsState(isImporting = isImporting, onImport = importFiles)
                    }
                    return@LazyColumn
                }

                if (!SettingsStore.value.notifyOnFinish && !hintDismissed) {
                    item {
                        NotificationHint(
                            modifier = Modifier.padding(bottom = 8.dp),
                            onEnable = {
                                SettingsStore.update { it.copy(notifyOnFinish = true) }
                                hintDismissed = true
                            },
                            onDismiss = {
                                SettingsStore.update { it.copy(notificationHintDismissed = true) }
                                hintDismissed = true
                            },
                        )
                    }
                }

                if (activeTasks.isNotEmpty()) {
                    item {
                        SectionCount(title = stringResource(Res.string.downloads_in_progress), count = activeTasks.size)
                    }
                    items(activeTasks, key = { "active_${it.id}" }) { task ->
                        DownloadingTaskCard(
                            task = task,
                            isUpdatingMetadata = task.kind == DownloadManager.Kind.METADATA,
                            onCancel = { onCancel(task.id) },
                            onRestart = { onRestart(task.id) },
                            onCopyLog = { copy(task.console) },
                            onCopyLink = { copy(task.url) },
                            onCopyError = { copy(errorReport(task)) },
                            onShowLog = { logTask = task },
                            onOpenCookies = onOpenCookies,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }

                item {
                    LibraryHeader(
                        count = visibleSongs.size,
                        totalCount = songs.size,
                        totalBytes = totalBytes,
                        isFiltered = isFiltered,
                        sort = sort,
                        onSortSelected = {
                            sort = it
                            SettingsStore.update { settings -> settings.copy(librarySort = it.persistedValue) }
                        },
                    )
                }

                if (songs.isNotEmpty() && (songs.size > 1 || isFiltered)) {
                    item {
                        LibraryFilterRow(
                            author = author,
                            formats = formats,
                            format = format,
                            missingCount = missingIds.size,
                            missingOnly = missingOnly,
                            hasFilters = hasFilters,
                            onArtistClick = { showArtistPicker = true },
                            onFormatSelected = {
                                format = it
                                if (it != null) missingOnly = false
                            },
                            onMissingClick = { missingOnly = !missingOnly },
                            onClearFilters = {
                                query = ""
                                author = null
                                format = null
                                missingOnly = false
                            },
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                }

                if (missingIds.isNotEmpty()) {
                    item {
                        MissingFilesBanner(
                            modifier = Modifier.padding(bottom = 8.dp),
                            count = missingIds.size,
                            showingMissing = missingOnly,
                            onToggle = { missingOnly = !missingOnly },
                            onRemove = { showMissingDelete = true },
                        )
                    }
                }

                if (visibleSongs.isEmpty()) {
                    item {
                        NoResultsState(
                            onClearFilters = {
                                query = ""
                                author = null
                                format = null
                                missingOnly = false
                            },
                        )
                    }
                } else if (groupedByDay) {
                    sections.forEach { section ->
                        item(key = "day_${section.dayStart}") {
                            DayHeader(dayStart = section.dayStart, count = section.songs.size)
                        }
                        itemsIndexed(section.songs, key = { _, song -> song.id }) { index, song ->
                            rowAction(song, index != section.songs.lastIndex)
                        }
                    }
                } else {
                    itemsIndexed(visibleSongs, key = { _, song -> song.id }) { index, song ->
                        rowAction(song, index != visibleSongs.lastIndex)
                    }
                }
            }

            ListScrollbar(listState, Modifier.align(Alignment.CenterEnd))
        }

        AnimatedVisibility(
            visible = selecting,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            SelectionBar(
                enabled = selected.isNotEmpty() && !updatingMetadata,
                onRedownload = {
                    redownloadTargets = selectedSongs
                    showRedownload = true
                },
                onUpdateMetadata = { selectedSongs.forEach(onUpdateMetadata) },
                onDelete = {
                    pendingDelete = selected.toList()
                    showDelete = true
                },
                onReveal = { selectedSongs.forEach { showInFolder(it.songPath) } },
                onExportM3u = { exportSongs(ExportFormat.M3U) },
                onExportCsv = { exportSongs(ExportFormat.CSV) },
            )
        }
    }

    if (showDelete) {
        val count = pendingDelete.size
        val single = if (count == 1) songs.firstOrNull { it.id == pendingDelete.first() } else null
        val title = when {
            single != null -> stringResource(Res.string.delete_song_title, single.songName)
            count == 1 -> stringResource(Res.string.delete_this_file)
            else -> pluralStringResource(Res.plurals.delete_songs_title, count, count)
        }
        val supporting = when {
            single != null -> {
                val folder = single.file.parentFile?.name.orEmpty()
                val size = sizes[single.id] ?: 0L
                if (size > 0) {
                    stringResource(Res.string.delete_song_message, folder, fileSizeText(size))
                } else {
                    stringResource(Res.string.delete_song_message_no_size, folder)
                }
            }

            else -> pluralStringResource(Res.plurals.delete_songs_message, count, count)
        }
        ActionDialog(
            onDismissRequest = { showDelete = false },
            icon = Icons.Outlined.DeleteOutline,
            title = title,
            supportingText = supporting,
            confirmText = stringResource(Res.string.delete),
            onConfirm = {
                val ids = pendingDelete
                showDelete = false
                pendingDelete = emptyList()
                closeSelection()
                LibraryStore.delete(ids, deleteFile = true)
            },
        )
    }

    if (showMissingDelete) {
        val count = missingIds.size
        ActionDialog(
            onDismissRequest = { showMissingDelete = false },
            icon = Icons.Outlined.ErrorOutline,
            title = stringResource(Res.string.remove_missing_title),
            supportingText = pluralStringResource(Res.plurals.remove_missing_message, count, count),
            confirmText = stringResource(Res.string.remove),
            onConfirm = {
                showMissingDelete = false
                LibraryStore.delete(missingIds, deleteFile = false)
                onMessage(desktopPlural(Res.plurals.removed_entries, count, count))
            },
        )
    }

    if (showRedownload) {
        val count = redownloadTargets.size
        ActionDialog(
            onDismissRequest = {
                showRedownload = false
                redownloadTargets = emptyList()
            },
            icon = Icons.Outlined.Refresh,
            title = pluralStringResource(Res.plurals.redownload_confirm_title, count, count),
            supportingText = pluralStringResource(Res.plurals.redownload_confirm_message, count, count),
            confirmText = stringResource(Res.string.redownload),
            onConfirm = {
                val targets = redownloadTargets
                showRedownload = false
                redownloadTargets = emptyList()
                closeSelection()
                targets.forEach(onRedownload)
            },
        )
    }

    if (showArtistPicker) {
        ArtistPickerDialog(
            artists = artists,
            selected = author,
            onSelect = {
                author = it
                showArtistPicker = false
            },
            onDismiss = { showArtistPicker = false },
        )
    }

    logSong?.let { song ->
        LogDialog(title = song.songName, log = song.consoleOutput, onDismiss = { logSong = null })
    }

    logTask?.let { task ->
        LogDialog(title = task.title, log = task.console, onDismiss = { logTask = null })
    }
}

@Composable
private fun LibrarySearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.height(44.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {}),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                stringResource(Res.string.search_downloads),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Filled.Clear,
                        contentDescription = stringResource(Res.string.clear),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCount(title: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.size(6.dp))
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DownloadingTaskCard(
    task: DownloadManager.Task,
    isUpdatingMetadata: Boolean,
    onCancel: () -> Unit,
    onRestart: () -> Unit,
    onCopyLog: () -> Unit,
    onCopyLink: () -> Unit,
    onCopyError: () -> Unit,
    onShowLog: () -> Unit,
    onOpenCookies: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val running = task.status == Status.QUEUED || task.status == Status.FETCHING || task.status == Status.DOWNLOADING
    val accent = when {
        task.status == Status.ERROR -> MaterialTheme.colorScheme.error
        running -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = when {
        isUpdatingMetadata && running -> stringResource(Res.string.updating_metadata)
        task.status == Status.QUEUED -> stringResource(Res.string.queued)
        task.status == Status.FETCHING -> stringResource(Res.string.fetching_metadata)
        task.status == Status.DOWNLOADING ->
            if (isUpdatingMetadata) stringResource(Res.string.updating_metadata)
            else stringResource(Res.string.downloading)
        task.status == Status.ERROR -> stringResource(Res.string.error)
        task.status == Status.CANCELED -> stringResource(Res.string.task_canceled)
        else -> stringResource(Res.string.status_completed)
    }
    val progressText = when (task.status) {
        Status.ERROR -> task.error.lines().firstOrNull().orEmpty().take(200)
        else -> task.console.lines().lastOrNull { it.isNotBlank() }.orEmpty().take(200)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (task.artworkUrl.isNotBlank()) {
                        AsyncImage(
                            model = task.artworkUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        task.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (task.subtitle.isNotBlank()) {
                        Text(
                            task.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when (task.status) {
                                Status.DONE -> Icons.Filled.CheckCircle
                                Status.ERROR -> Icons.Filled.Error
                                Status.CANCELED -> Icons.Filled.Cancel
                                else -> Icons.Outlined.Download
                            },
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(label, style = MaterialTheme.typography.labelMedium, color = accent)
                        if (running && !isUpdatingMetadata && task.progress > 0f) {
                            Text(
                                " · ${(task.progress * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                IconButton(onClick = onShowLog) {
                    Icon(Icons.Outlined.Terminal, contentDescription = stringResource(Res.string.open_log))
                }
            }

            if (running) {
                Spacer(Modifier.height(12.dp))
                if (task.progress > 0f || isUpdatingMetadata) {
                    LinearProgressIndicator(
                        progress = { if (isUpdatingMetadata) 0.5f else task.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (progressText.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        progressText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (task.status == Status.ERROR && task.error.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    task.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TaskChip(Icons.Outlined.ContentCopy, stringResource(Res.string.copy_log), onCopyLog)
                TaskChip(Icons.Outlined.Link, stringResource(Res.string.copy_link), onCopyLink, enabled = task.url.isNotBlank())
                if (task.status == Status.ERROR && task.signInRequired) {
                    TaskChip(Icons.Outlined.Cookie, stringResource(Res.string.add_cookies_here), onOpenCookies, MaterialTheme.colorScheme.error)
                }
                if (task.status == Status.ERROR) {
                    TaskChip(Icons.Outlined.ErrorOutline, stringResource(Res.string.copy_error_report), onCopyError, MaterialTheme.colorScheme.error)
                    TaskChip(Icons.Outlined.RestartAlt, stringResource(Res.string.restart), onRestart, MaterialTheme.colorScheme.secondary)
                }
                if (running) {
                    TaskChip(Icons.Filled.Cancel, stringResource(Res.string.cancel), onCancel, MaterialTheme.colorScheme.secondary)
                }
            }
        }
    }
}

@Composable
private fun TaskChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    enabled: Boolean = true,
) {
    TextButton(onClick = onClick, enabled = enabled) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = tint)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun LibraryHeader(
    count: Int,
    totalCount: Int,
    totalBytes: Long,
    isFiltered: Boolean,
    sort: LibrarySort,
    onSortSelected: (LibrarySort) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Res.string.downloads), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(6.dp))
        Text(
            buildString {
                append(
                    if (isFiltered) stringResource(Res.string.library_count_filtered, count, totalCount)
                    else totalCount.toString(),
                )
                if (totalBytes > 0L) append(" · ${fileSizeText(totalBytes)}")
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        SortControl(sort = sort, onSelect = onSortSelected)
    }
}

@Composable
private fun SortControl(sort: LibrarySort, onSelect: (LibrarySort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Icon(Icons.Outlined.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(sortLabel(sort), style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DesktopMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            LibrarySort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(sortLabel(option)) },
                    leadingIcon = {
                        if (option == sort) {
                            Icon(Icons.Outlined.Check, null, modifier = Modifier.size(18.dp))
                        } else {
                            Spacer(Modifier.size(18.dp))
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun sortLabel(sort: LibrarySort): String = when (sort) {
    LibrarySort.NEWEST -> stringResource(Res.string.sort_newest)
    LibrarySort.OLDEST -> stringResource(Res.string.sort_oldest)
    LibrarySort.TITLE -> stringResource(Res.string.sort_title)
    LibrarySort.ARTIST -> stringResource(Res.string.sort_artist)
    LibrarySort.DURATION -> stringResource(Res.string.sort_duration)
    LibrarySort.SIZE -> stringResource(Res.string.sort_size)
}

@Composable
private fun LibraryFilterRow(
    author: String?,
    formats: List<LibraryFormat>,
    format: String?,
    missingCount: Int,
    missingOnly: Boolean,
    hasFilters: Boolean,
    onArtistClick: () -> Unit,
    onFormatSelected: (String?) -> Unit,
    onMissingClick: () -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = author != null,
                onClick = onArtistClick,
                label = {
                    Text(
                        if (author == null) stringResource(Res.string.artist)
                        else if (author.isBlank()) stringResource(Res.string.unknown_artist)
                        else author,
                        fontWeight = if (author != null) FontWeight.SemiBold else FontWeight.Normal,
                    )
                },
                leadingIcon = {
                    Icon(Icons.Outlined.Person, null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                },
                trailingIcon = { Icon(Icons.Filled.KeyboardArrowDown, null) },
            )
            if (formats.size > 1) {
                var expanded by remember { mutableStateOf(false) }
                Box {
                    FilterChip(
                        selected = format != null,
                        onClick = { expanded = true },
                        label = {
                            Text(
                                format ?: stringResource(Res.string.format),
                                fontWeight = if (format != null) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Outlined.AudioFile, null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                        },
                        trailingIcon = { Icon(Icons.Filled.KeyboardArrowDown, null) },
                    )
                    DesktopMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.all_formats)) },
                            leadingIcon = {
                                if (format == null) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                                else Spacer(Modifier.size(18.dp))
                            },
                            onClick = {
                                expanded = false
                                onFormatSelected(null)
                            },
                        )
                        formats.forEach { entry ->
                            DropdownMenuItem(
                                text = { Text("${entry.name} (${entry.count})") },
                                leadingIcon = {
                                    if (format == entry.name) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                                    else Spacer(Modifier.size(18.dp))
                                },
                                onClick = {
                                    expanded = false
                                    onFormatSelected(entry.name)
                                },
                            )
                        }
                    }
                }
            }
            if (missingCount > 0) {
                FilterChip(
                    selected = missingOnly,
                    onClick = onMissingClick,
                    label = {
                        Text(
                            stringResource(Res.string.missing_count, missingCount),
                            fontWeight = if (missingOnly) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Outlined.ErrorOutline, null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                    },
                )
            }
        }
        if (hasFilters) {
            TextButton(onClick = onClearFilters) { Text(stringResource(Res.string.clear)) }
        }
    }
}

@Composable
private fun DayHeader(dayStart: Long, count: Int) {
    val date = if (dayStart <= 0L) null else Instant.ofEpochMilli(dayStart).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    val label = when {
        date == null -> stringResource(Res.string.unknown_date)
        date == today -> stringResource(Res.string.today)
        date == today.minusDays(1) -> stringResource(Res.string.yesterday)
        else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date)
    }
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
            .padding(start = 4.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(6.dp))
        Text(count.toString(), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadedSongRow(
    song: DownloadedSong,
    fileSize: Long,
    selectionMode: Boolean,
    selected: Boolean,
    isUpdatingMetadata: Boolean,
    metadataUpdateEnabled: Boolean,
    showDivider: Boolean,
    onSelect: () -> Unit,
    onPlay: () -> Unit,
    onCopyLink: () -> Unit,
    onShowLog: () -> Unit,
    onReveal: () -> Unit,
    onOpenInSpotify: () -> Unit,
    onDelete: () -> Unit,
    onRedownload: () -> Unit,
    onUpdateMetadata: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isAvailable = fileSize > 0L
    val rowColor = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val secondary = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.74f)
    else MaterialTheme.colorScheme.onSurfaceVariant
    val format = song.format.uppercase()
    val artist = song.songAuthor.trim().ifBlank { stringResource(Res.string.unknown_artist) }
    val formatLabel = formatWithBitrate(format, fileSize, song.songDuration)

    Box {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(rowColor)
                    .combinedClickable(
                        onClick = { if (selectionMode) onSelect() else onPlay() },
                        onLongClick = { if (!selectionMode) onSelect() },
                    )
                    .padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectionMode) {
                    Checkbox(checked = selected, onCheckedChange = { onSelect() }, modifier = Modifier.padding(end = 6.dp))
                }
                Box(
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    if (song.thumbnailUrl.isNotBlank()) {
                        AsyncImage(
                            model = song.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (isUpdatingMetadata) {
                        Box(
                            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.songName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        buildAnnotatedString {
                            append(artist)
                            append(" · ")
                            append(compactDuration(song.songDuration))
                            if (formatLabel.isNotBlank()) {
                                append(" · ")
                                append(formatLabel)
                            }
                            if (fileSize > 0L) {
                                append(" · ")
                                append(fileSizeText(fileSize))
                            }
                            if (!isAvailable) {
                                append(" · ")
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.error)) {
                                    append(stringResource(Res.string.unavailable))
                                }
                            }
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
                        color = secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!selectionMode) {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(Res.string.more), tint = secondary)
                    }
                }
            }
            if (showDivider) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 72.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }
        }

        DesktopMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            LibraryMenuItem(Icons.Outlined.OpenInNew, stringResource(Res.string.open_in_spotify), enabled = song.songUrl.isNotBlank()) {
                menuExpanded = false
                onOpenInSpotify()
            }
            LibraryMenuItem(Icons.Outlined.ContentCopy, stringResource(Res.string.copy_link), enabled = song.songUrl.isNotBlank()) {
                menuExpanded = false
                onCopyLink()
            }
            HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            LibraryMenuItem(Icons.Outlined.Folder, stringResource(Res.string.show_in_folder), enabled = isAvailable) {
                menuExpanded = false
                onReveal()
            }
            HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            LibraryMenuItem(Icons.Outlined.Terminal, stringResource(Res.string.open_log)) {
                menuExpanded = false
                onShowLog()
            }
            LibraryMenuItem(Icons.Outlined.Refresh, stringResource(Res.string.redownload)) {
                menuExpanded = false
                onRedownload()
            }
            LibraryMenuItem(
                icon = Icons.Outlined.AutoAwesome,
                text = if (isUpdatingMetadata) stringResource(Res.string.updating_metadata)
                else stringResource(Res.string.update_metadata),
                enabled = metadataUpdateEnabled && !isUpdatingMetadata,
            ) {
                menuExpanded = false
                onUpdateMetadata()
            }
            HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            LibraryMenuItem(Icons.Outlined.DeleteOutline, stringResource(Res.string.delete), error = true) {
                menuExpanded = false
                onDelete()
            }
        }
    }
}

@Composable
private fun LibraryMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    enabled: Boolean = true,
    error: Boolean = false,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text, color = if (error) MaterialTheme.colorScheme.error else LocalContentColor.current) },
        leadingIcon = {
            Icon(
                icon,
                contentDescription = null,
                tint = if (error) MaterialTheme.colorScheme.error else LocalContentColor.current,
            )
        },
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
private fun SelectionBar(
    enabled: Boolean,
    onRedownload: () -> Unit,
    onUpdateMetadata: () -> Unit,
    onDelete: () -> Unit,
    onReveal: () -> Unit,
    onExportM3u: () -> Unit,
    onExportCsv: () -> Unit,
) {
    var more by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onRedownload, enabled = enabled) {
                Icon(Icons.Outlined.Refresh, contentDescription = stringResource(Res.string.redownload))
            }
            IconButton(onClick = onUpdateMetadata, enabled = enabled) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = stringResource(Res.string.update_metadata))
            }
            IconButton(onClick = onDelete, enabled = enabled) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(Res.string.delete), tint = MaterialTheme.colorScheme.error)
            }
            Box {
                IconButton(onClick = { more = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(Res.string.more_options))
                }
                DesktopMenu(expanded = more, onDismissRequest = { more = false }) {
                    LibraryMenuItem(Icons.Outlined.Folder, stringResource(Res.string.show_in_folder), enabled = enabled) {
                        more = false
                        onReveal()
                    }
                    LibraryMenuItem(Icons.Outlined.QueueMusic, stringResource(Res.string.export_playlist), enabled = enabled) {
                        more = false
                        onExportM3u()
                    }
                    LibraryMenuItem(Icons.Outlined.Description, stringResource(Res.string.export_csv), enabled = enabled) {
                        more = false
                        onExportCsv()
                    }
                }
            }
        }
    }
}

@Composable
private fun MissingFilesBanner(
    count: Int,
    showingMissing: Boolean,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, modifier = Modifier.padding(top = 2.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    pluralStringResource(Res.plurals.missing_files_title, count, count),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(Res.string.missing_files_desc),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row {
                    TextButton(
                        onClick = onToggle,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
                    ) {
                        Text(
                            if (showingMissing) stringResource(Res.string.show_all_files)
                            else stringResource(Res.string.review_missing_files),
                        )
                    }
                    TextButton(
                        onClick = onRemove,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
                    ) {
                        Text(stringResource(Res.string.remove_entries))
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationHint(onEnable: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.padding(top = 2.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(stringResource(Res.string.notification_hint_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(Res.string.notification_hint_desc),
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(
                    onClick = onEnable,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
                ) {
                    Text(stringResource(Res.string.enable_notifications_action))
                }
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.dismiss)) }
        }
    }
}

@Composable
private fun EmptyDownloadsState(isImporting: Boolean, onImport: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 72.dp, horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.DownloadForOffline,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(Res.string.downloads_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(Res.string.downloads_empty_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        TextButton(onClick = onImport, enabled = !isImporting) {
            if (isImporting) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Outlined.LibraryAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.size(8.dp))
            Text(stringResource(Res.string.import_existing_files))
        }
    }
}

@Composable
private fun NoResultsState(onClearFilters: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Outlined.SearchOff,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(12.dp))
        Text(stringResource(Res.string.no_results_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(Res.string.no_results_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onClearFilters) { Text(stringResource(Res.string.clear_filters)) }
    }
}

@Composable
private fun ArtistPickerDialog(
    artists: List<ArtistEntry>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(artists, query) {
        if (query.isBlank()) artists
        else artists.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.width(380.dp).heightIn(max = 560.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(Res.string.filter_artist), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    placeholder = { Text(stringResource(Res.string.search_artists)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.clear))
                            }
                        }
                    },
                )
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    item(key = "all") {
                        ArtistRow(
                            label = stringResource(Res.string.all_artists),
                            count = artists.sumOf { it.count },
                            selected = selected == null,
                            onClick = { onSelect(null) },
                        )
                    }
                    items(filtered, key = { it.name }) { artist ->
                        ArtistRow(
                            label = artist.name.ifBlank { stringResource(Res.string.unknown_artist) },
                            count = artist.count,
                            selected = selected == artist.name,
                            onClick = { onSelect(artist.name) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistRow(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.weight(1f).padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(count.toString(), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LogDialog(title: String, log: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.width(720.dp).heightIn(max = 620.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = {
                        runCatching {
                            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(log), null)
                        }
                    }) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.copy_log))
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) }
                }
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    val logState = rememberScrollState()
                    Box {
                        Text(
                            text = log.ifBlank { stringResource(Res.string.download_log_empty) },
                            modifier = Modifier.fillMaxSize().verticalScroll(logState).padding(12.dp),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                        ColumnScrollbar(logState, Modifier.align(Alignment.CenterEnd))
                    }
                }
            }
        }
    }
}

private fun errorReport(task: DownloadManager.Task): String = buildString {
    appendLine("Spowlo ${BuildInfo.VERSION_NAME}")
    appendLine("Task: ${task.title}")
    appendLine("URL: ${task.url}")
    appendLine("Status: ${task.status}")
    appendLine()
    appendLine(task.error)
    appendLine()
    appendLine(task.console.takeLast(20_000))
}

fun showInFolder(path: String) {
    val file = File(path)
    if (!file.exists()) return
    val uri = file.toURI().toString()
    val revealed = runCatching {
        ProcessBuilder(
            "dbus-send", "--session",
            "--dest=org.freedesktop.FileManager1",
            "--type=method_call",
            "/org/freedesktop/FileManager1",
            "org.freedesktop.FileManager1.ShowItems",
            "array:string:$uri", "string:",
        ).start().waitFor() == 0
    }.getOrDefault(false)
    if (!revealed) openPath(file.parentFile?.absolutePath ?: path)
}

fun chooseSaveFile(defaultName: String): File? = runCatching {
    val chooser = javax.swing.JFileChooser().apply {
        dialogTitle = desktopString(Res.string.export)
        selectedFile = File(defaultName)
    }
    if (chooser.showSaveDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}.getOrNull()

fun fileSizeText(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (unit == 0) "${bytes} B" else String.format("%.1f %s", value, units[unit])
}

private val BITRATE_STEPS = intArrayOf(64, 96, 128, 160, 192, 224, 256, 320)
private val LOSSY_EXTENSIONS = setOf("MP3", "M4A", "AAC", "OPUS", "OGG")

private fun formatWithBitrate(format: String, fileSize: Long, duration: Double): String {
    if (format !in LOSSY_EXTENSIONS || fileSize <= 0L || duration <= 0.0) return format
    val kbps = (fileSize * 8.0 / duration / 1000.0).roundToInt()
    val nearest = BITRATE_STEPS.minByOrNull { abs(it - kbps) } ?: return format
    return "$format $nearest"
}

private fun compactDuration(seconds: Double): String {
    val total = seconds.roundToInt().coerceAtLeast(0)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

private fun comparatorFor(sort: LibrarySort, sizes: Map<Long, Long>): Comparator<DownloadedSong> =
    when (sort) {
        LibrarySort.NEWEST -> compareBy<DownloadedSong> { it.downloadedAt <= 0L }
            .thenByDescending { it.downloadedAt }
            .thenByDescending { it.id }

        LibrarySort.OLDEST -> compareBy<DownloadedSong> { it.downloadedAt <= 0L }
            .thenBy { it.downloadedAt }
            .thenBy { it.id }

        LibrarySort.TITLE -> compareBy<DownloadedSong, String>(String.CASE_INSENSITIVE_ORDER) { it.songName }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.songAuthor }

        LibrarySort.ARTIST -> compareBy<DownloadedSong, String>(String.CASE_INSENSITIVE_ORDER) { it.songAuthor.trim() }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.songName }

        LibrarySort.DURATION -> compareByDescending<DownloadedSong> { it.songDuration }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.songName }

        LibrarySort.SIZE -> compareByDescending<DownloadedSong> { sizes[it.id] ?: 0L }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.songName }
    }

private fun dayStartOf(timestamp: Long): Long =
    if (timestamp <= 0L) 0L
    else Instant.ofEpochMilli(timestamp)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()

private val DIACRITICS = Regex("\\p{M}+")

private fun normalizeSearch(value: String): String =
    java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .lowercase()

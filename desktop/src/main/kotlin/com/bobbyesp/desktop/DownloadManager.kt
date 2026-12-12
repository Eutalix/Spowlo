package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import com.bobbyesp.library.SpotDLRequest
import com.bobbyesp.library.domain.model.SpotifySong
import com.bobbyesp.spowlo.utils.SpotifyCollection
import com.bobbyesp.spowlo.utils.SpotifyMetadataFetcher
import com.bobbyesp.spowlo.utils.UrlValidator
import com.bobbyesp.spowlo.utils.toSpotifySong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class DownloadManager(private val runtime: SpotDLRuntime) {

    @Serializable
    enum class Status { QUEUED, FETCHING, DOWNLOADING, DONE, ERROR, CANCELED }

    @Serializable
    enum class Kind { NORMAL, REDOWNLOAD, METADATA }

    @Serializable
    data class Task(
        val id: String,
        val url: String,
        val title: String = url,
        val subtitle: String = "",
        val artworkUrl: String = "",
        val status: Status = Status.QUEUED,
        val progress: Float = 0f,
        val etaSeconds: Long = 0,
        val console: String = "",
        val error: String = "",
        val filePaths: List<String> = emptyList(),
        val createdAt: Long = System.currentTimeMillis(),
        val kind: Kind = Kind.NORMAL,
        val libraryId: Long = 0,
        val targetPath: String = "",
        val signInRequired: Boolean = false,
        val songs: List<SpotifySong> = emptyList(),
        val overallProgress: Boolean = false,
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val audioExtensions = setOf("mp3", "flac", "ogg", "opus", "m4a", "wav")

    private val _tasks = MutableStateFlow(loadHistory())
    val tasks = _tasks.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val running = LinkedHashMap<String, Job>()
    private val claimedFiles = _tasks.value.flatMapTo(HashSet()) { it.filePaths }

    init {
        SpotDLTemp.clear()
    }

    fun enqueue(url: String): String? {
        if (!UrlValidator.isDownloadable(url)) return null
        val task = Task(id = UUID.randomUUID().toString(), url = UrlValidator.normalize(url))
        _tasks.update { listOf(task) + it }
        startWorker()
        return task.id
    }

    fun enqueueCollection(name: String, songs: List<SpotifySong>, sourceUrl: String = ""): String? {
        if (songs.isEmpty()) return null
        val task = Task(
            id = UUID.randomUUID().toString(),
            url = sourceUrl.ifBlank { "spotify:collection:${UUID.randomUUID()}" },
            title = name,
            subtitle = desktopPlural(Res.plurals.song_count, songs.size, songs.size),
            artworkUrl = songs.firstNotNullOfOrNull { it.cover_url.takeIf(String::isNotBlank) }.orEmpty(),
            songs = songs,
        )
        _tasks.update { listOf(task) + it }
        startWorker()
        return task.id
    }

    fun cancel(id: String) {
        runtime.cancel(id)
        update(id) { it.copy(status = Status.CANCELED, error = desktopString(Res.string.task_canceled)) }
        startWorker()
    }

    fun retry(id: String) {
        update(id) {
            it.copy(
                status = Status.QUEUED,
                progress = 0f,
                error = "",
                console = "",
                signInRequired = false,
                overallProgress = false,
            )
        }
        startWorker()
    }

    fun restart(id: String) = retry(id)

    fun remove(id: String) {
        _tasks.update { list -> list.filterNot { it.id == id } }
    }

    fun enqueueRedownload(song: DownloadedSong): Boolean = enqueueLibraryTask(song, Kind.REDOWNLOAD)

    fun enqueueMetadataUpdate(song: DownloadedSong): Boolean = enqueueLibraryTask(song, Kind.METADATA)

    private fun enqueueLibraryTask(song: DownloadedSong, kind: Kind): Boolean {
        if (song.id <= 0L) return false
        val busy = _tasks.value.any {
            it.libraryId == song.id && it.kind == kind &&
                it.status != Status.DONE && it.status != Status.ERROR && it.status != Status.CANCELED
        }
        if (busy) return false
        val task = Task(
            id = UUID.randomUUID().toString(),
            url = song.songUrl,
            title = song.songName,
            subtitle = song.songAuthor,
            artworkUrl = song.thumbnailUrl,
            kind = kind,
            libraryId = song.id,
            targetPath = song.songPath,
        )
        _tasks.update { listOf(task) + it }
        startWorker()
        return true
    }

    private fun startWorker() {
        scope.launch { dispatch() }
    }

    private fun dispatch() {
        synchronized(lock) {
            val limit = SettingsStore.value.threads.coerceIn(1, 16)
            while (running.size < limit) {
                val next = claimNext() ?: break
                running[next.id] = scope.launch {
                    try {
                        runTask(next)
                    } finally {
                        synchronized(lock) {
                            running.remove(next.id)
                            dispatch()
                            if (running.isEmpty()) SpotDLTemp.clear()
                        }
                    }
                }
            }
        }
    }

    private fun claimNext(): Task? {
        var claimed: Task? = null
        _tasks.update { list ->
            if (claimed != null) return@update list
            val index = list.indexOfFirst { it.status == Status.QUEUED && it.id !in running }
            if (index < 0) return@update list
            claimed = list[index]
            list.toMutableList().also { it[index] = it[index].copy(status = Status.FETCHING) }
        }
        return claimed
    }

    private suspend fun runTask(task: Task) {
        val settings = SettingsStore.value
        val metadataFile = File(DesktopConfig.metadataDir, "${task.id}.spotdl")
        try {
            update(task.id) { it.copy(status = Status.FETCHING) }
            val libraryEntry = if (task.kind == Kind.NORMAL) null else LibraryStore.byId(task.libraryId)
            if (task.kind != Kind.NORMAL && libraryEntry == null) {
                fail(task.id, desktopString(Res.string.download_not_in_library))
                return
            }
            val resolvedTrack = if (task.kind == Kind.NORMAL) null else
                LibraryMatcher.findTrack(libraryEntry!!)
            if (task.kind != Kind.NORMAL && resolvedTrack == null) {
                fail(task.id, desktopString(Res.string.download_no_spotify_match))
                return
            }
            val resolved = when {
                task.songs.isNotEmpty() ->
                    ResolvedSongs(task.songs, task.title.takeIf { task.songs.size > 1 })
                task.kind == Kind.NORMAL -> resolveSongs(task.url)
                else -> ResolvedSongs(listOf(resolvedTrack!!.toSpotifySong()), null)
            }
            val songs = resolved.songs
            if (songs.isEmpty()) {
                if (task.kind == Kind.NORMAL) fail(task.id, desktopString(Res.string.download_no_tracks))
                return
            }

            if (task.kind == Kind.NORMAL) {
                if (task.songs.isEmpty()) {
                    val preview = SpotifyMetadataFetcher.fetchLinkPreview(task.url)
                    update(task.id) {
                        it.copy(
                            title = preview?.name ?: songs.firstOrNull()?.name ?: task.url,
                            subtitle = preview?.subtitle ?: songs.firstOrNull()?.artist.orEmpty(),
                            artworkUrl = preview?.artworkUrl.orEmpty(),
                        )
                    }
                }
                update(task.id) { it.copy(status = Status.DOWNLOADING) }
            } else {
                update(task.id) {
                    it.copy(
                        title = libraryEntry!!.songName.ifBlank { songs.firstOrNull()?.name.orEmpty() },
                        subtitle = libraryEntry!!.songAuthor,
                        artworkUrl = libraryEntry!!.thumbnailUrl,
                        targetPath = libraryEntry!!.songPath,
                        status = Status.DOWNLOADING,
                    )
                }
            }

            metadataFile.parentFile?.mkdirs()
            metadataFile.writeText(json.encodeToString(songs))
            val startedAt = System.currentTimeMillis()

            val first = runCatching {
                runtime.execute(
                    request = buildRequest(
                        settings,
                        metadataFile,
                        task,
                        dontFilter = settings.dontFilter,
                        collectionName = resolved.collectionName,
                    ),
                    processId = task.id,
                    callback = { progress, eta, line -> onLine(task.id, progress, eta, line) },
                )
            }

            val canRetryWithoutFilter = task.kind != Kind.METADATA
            val result = if (canRetryWithoutFilter && first.isFailure &&
                isNotFound(first.exceptionOrNull()) && !settings.dontFilter
            ) {
                onLine(task.id, 0f, 0L, desktopString(Res.string.retrying_without_filter))
                runCatching {
                    runtime.execute(
                        request = buildRequest(
                            settings,
                            metadataFile,
                            task,
                            dontFilter = true,
                            collectionName = resolved.collectionName,
                        ),
                        processId = task.id,
                        callback = { progress, eta, line -> onLine(task.id, progress, eta, line) },
                    )
                }
            } else {
                first
            }

            result.fold(
                onSuccess = { response ->
                    val console = cleanConsole(response.output)
                    val files = if (task.kind == Kind.METADATA) {
                        listOfNotNull(libraryEntry?.songPath?.takeIf { File(it).isFile })
                    } else {
                        collectFiles(settings.downloadRoot(), startedAt)
                    }
                    when (task.kind) {
                        Kind.NORMAL -> if (!settings.incognito) {
                            recordDownloads(songs, files, console)
                        }
                        Kind.REDOWNLOAD -> libraryEntry?.let { entry ->
                            val updated = resolvedTrack?.let { entry.withTrackFields(it) } ?: entry
                            LibraryStore.update(
                                updated.copy(
                                    songPath = files.firstOrNull() ?: entry.songPath,
                                    consoleOutput = console,
                                    downloadedAt = System.currentTimeMillis(),
                                    extractor = "Spowlo",
                                )
                            )
                        }

                        Kind.METADATA -> libraryEntry?.let { entry ->
                            val updated = resolvedTrack?.let { entry.withTrackFields(it) } ?: entry
                            LibraryStore.update(updated.copy(consoleOutput = console, extractor = "Spowlo"))
                        }
                    }
                    update(task.id) {
                        it.copy(status = Status.DONE, progress = 1f, filePaths = files)
                    }
                                if (task.kind == Kind.NORMAL) {
                        val count = LibraryStore.songs.value.count { it.songPath in files }
                        val finished = if (count > 0) count else files.size
                        notify(
                            desktopString(Res.string.download_finish_notification),
                            desktopPlural(Res.plurals.finished_files, finished, task.title, finished),
                        )
                    }
                },
                onFailure = { error ->
                    if (error is com.bobbyesp.library.util.exceptions.CanceledException) {
                        update(task.id) { it.copy(status = Status.CANCELED) }
                                    } else {
                        fail(
                            task.id,
                            cleanConsole(error.message ?: desktopString(Res.string.download_error_msg)),
                            signInRequired = error.requiresYoutubeSignIn(),
                        )
                        if (task.kind == Kind.NORMAL) {
                            notify(desktopString(Res.string.download_failed_title), task.title)
                        }
                    }
                },
            )
        } catch (error: Exception) {
            fail(task.id, error.message ?: desktopString(Res.string.download_error_msg))
        } finally {
            metadataFile.delete()
        }
    }

    private data class ResolvedSongs(val songs: List<SpotifySong>, val collectionName: String?)

    private suspend fun resolveSongs(url: String): ResolvedSongs = when (UrlValidator.classify(url)) {
        UrlValidator.Type.SpotifyTrack ->
            ResolvedSongs(
                SpotifyMetadataFetcher.fetchTrackFromUrl(url)?.let { listOf(it.toSpotifySong()) }.orEmpty(),
                null,
            )

        UrlValidator.Type.SpotifyAlbum,
        UrlValidator.Type.SpotifyPlaylist ->
            SpotifyMetadataFetcher.fetchCollectionFromUrl(url)?.let {
                ResolvedSongs(it.songs, it.name)
            } ?: ResolvedSongs(emptyList(), null)

        else -> ResolvedSongs(emptyList(), null)
    }

    private fun buildRequest(
        settings: Settings,
        metadataFile: File,
        task: Task,
        dontFilter: Boolean,
        collectionName: String?,
    ): SpotDLRequest {
        val root = settings.downloadRoot()
        val inPlace = task.kind != Kind.NORMAL && task.targetPath.isNotBlank()
        val template = if (inPlace) inPlaceTemplate(root, task.targetPath) else
            File(root, settings.outputTemplate(collectionName)).absolutePath
        val format = if (inPlace) File(task.targetPath).extension.ifBlank { settings.audioFormat } else
            settings.audioFormat
        return SpotDLRequest().apply {
            addOption("download", metadataFile.absolutePath)
            addOption("--output", template)
            addOption("--format", format)
            if (task.kind == Kind.REDOWNLOAD) addOption("--overwrite", "force")
            if (task.kind == Kind.METADATA) addOption("--overwrite", "metadata")
            if (settings.preserveOriginalAudio) {
                addOption("--bitrate", "disable")
            } else {
                addOption("--bitrate", settings.bitrate)
            }
            addOption("--threads", settings.threads)
            if (settings.proxy.isNotBlank()) addOption("--proxy", settings.proxy)
            if (
                settings.youtubeCookies &&
                settings.cookiesFile.isNotBlank() &&
                File(settings.cookiesFile).isFile
            ) {
                addOption("--cookie-file", settings.cookiesFile)
            }
            if (dontFilter) addOption("--dont-filter-results")
            if (settings.useYtMetadata) addOption("--ytm-data")

            if (!settings.downloadLyrics) {
                addOption("--lyrics")
            } else if (settings.lyricProviders.isNotEmpty()) {
                addOption("--lyrics")
                if ("Synced" in settings.lyricProviders) addOption("synced")
                if ("Genius" in settings.lyricProviders) addOption("genius")
                if ("Musixmatch" in settings.lyricProviders) addOption("musixmatch")
                if ("AZLyrics" in settings.lyricProviders) addOption("azlyrics")
            }

            if (settings.sponsorBlock) addOption("--sponsor-block")
            if (settings.onlyVerifiedResults) addOption("--only-verified-results")
            if (settings.skipExplicit) addOption("--skip-explicit")
            if (settings.generateLrc) addOption("--generate-lrc")
            if (settings.skipAlbumArt) addOption("--skip-album-art")
            if (settings.playlistNumbering) {
                addOption("--playlist-numbering")
                if (settings.playlistRetainTrackCover) addOption("--playlist-retain-track-cover")
            }

            if (settings.audioProviders.isNotEmpty()) {
                addOption("--audio")
                if ("YouTube" in settings.audioProviders) addOption("youtube")
                if ("YouTube Music" in settings.audioProviders) addOption("youtube-music")
                if ("Soundcloud" in settings.audioProviders) addOption("soundcloud")
                if ("Bandcamp" in settings.audioProviders) addOption("bandcamp")
                if ("Piped" in settings.audioProviders) addOption("piped")
            }

            if (settings.audioProviders.isEmpty() ||
                settings.audioProviders.any { it in YOUTUBE_PROVIDERS }
            ) {
                runtime.jsRuntimeArgument()?.let { addOption("--yt-dlp-args", it) }
            }
        }
    }

    private fun onLine(id: String, progress: Float, eta: Long, line: String) {
        val totalPercent = TOTAL_PROGRESS.find(line)?.groupValues?.get(1)?.toFloatOrNull()
        update(id) {
            val next = when {
                totalPercent != null -> totalPercent / 100f
                it.overallProgress -> it.progress
                line.contains('%') -> progress
                else -> it.progress
            }
            it.copy(
                progress = next.coerceIn(0f, 1f),
                overallProgress = it.overallProgress || totalPercent != null,
                etaSeconds = if (totalPercent != null) eta else it.etaSeconds,
                console = appendConsole(it.console, line),
            )
        }
    }

    // Android drops truncated progress lines and consecutive repeats before storing a log.
    private fun cleanConsole(raw: String): String {
        val lines = mutableListOf<String>()
        raw.split('\n').forEach { line ->
            val trimmed = line.trimEnd()
            if (trimmed.contains('…') || lines.lastOrNull() == trimmed) return@forEach
            lines += trimmed
        }
        return lines.joinToString("\n").takeLast(MAX_STORED_LOG)
    }

    private fun appendConsole(current: String, line: String): String {
        val trimmed = line.trimEnd()
        if (trimmed.isEmpty() || trimmed.contains('…') || current.lineSequence().lastOrNull() == trimmed) {
            return current
        }
        val next = if (current.isEmpty()) trimmed else "$current\n$trimmed"
        return if (next.length > MAX_CONSOLE) next.takeLast(MAX_CONSOLE) else next
    }

    private fun collectFiles(root: File, startedAt: Long): List<String> = synchronized(lock) {
        runCatching {
            root.walkTopDown()
                .filter { it.isFile && it.extension.lowercase() in audioExtensions }
                .filter { it.lastModified() >= startedAt - 3_000 }
                .map { it.absolutePath }
                .filter { claimedFiles.add(it) }
                .toList()
        }.getOrDefault(emptyList())
    }

    private fun isNotFound(error: Throwable?): Boolean =
        generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .any { it.contains("LookupError") || it.contains("No results found") }

    private fun fail(id: String, message: String, signInRequired: Boolean = false) {
        update(id) {
            it.copy(status = Status.ERROR, error = cleanConsole(message), signInRequired = signInRequired)
        }
    }

    private fun inPlaceTemplate(root: File, path: String): String {
        val file = File(path)
        val relative = file.absolutePath
            .removePrefix(root.absolutePath)
            .trimStart(File.separatorChar)
            .substringBeforeLast('.')
        return File(root, "$relative.{output-ext}").absolutePath
    }

    private fun recordDownloads(songs: List<SpotifySong>, files: List<String>, console: String) {
        if (files.isEmpty()) return
        val now = System.currentTimeMillis()
        fun entry(song: SpotifySong, path: String) = DownloadedSong(
            songName = song.name,
            songAuthor = song.artists.firstOrNull().orEmpty().ifBlank { song.artist },
            songUrl = song.url,
            thumbnailUrl = song.cover_url,
            songPath = path,
            songDuration = song.duration,
            consoleOutput = console,
            downloadedAt = now,
        )
        if (songs.size == 1 && files.size == 1) {
            LibraryStore.insert(entry(songs.first(), files.first()))
            return
        }
        val keys = files.associateWith { File(it).nameWithoutExtension.matchKey() }
        val used = mutableSetOf<String>()
        val entries = songs.mapNotNull { song ->
            val titleKey = song.name.matchKey()
            if (titleKey.isEmpty()) return@mapNotNull null
            val artistKeys = (song.artists + song.artist).map { it.matchKey() }.filter { it.isNotEmpty() }
            val candidates = files.filter { path ->
                path !in used && keys.getValue(path).contains(titleKey)
            }
            val match = candidates.firstOrNull { path -> artistKeys.any { keys.getValue(path).contains(it) } }
                ?: candidates.firstOrNull()
                ?: return@mapNotNull null
            used += match
            entry(song, match)
        }
        LibraryStore.insertAll(entries)
    }

    private fun String.matchKey(): String = lowercase().filter { it.isLetterOrDigit() }

    private fun Throwable.requiresYoutubeSignIn(): Boolean =
        generateSequence(this) { it.cause }.any {
            YOUTUBE_AUTH_REGEX.containsMatchIn(it.message.orEmpty())
        }

    // The queue is session state, like on Android, the library is what survives a restart.
    private fun loadHistory(): List<Task> = emptyList()

    private fun update(id: String, block: (Task) -> Task) {
        _tasks.update { list -> list.map { if (it.id == id) block(it) else it } }
    }

    private var trayIcon: java.awt.TrayIcon? = null

    private fun notify(title: String, message: String) {
        if (!SettingsStore.value.notifyOnFinish) return
        if (DesktopConfig.isWindows) {
            notifyWindows(title, message)
            return
        }
        runCatching {
            ProcessBuilder("notify-send", "-a", "Spowlo", title, message).start()
        }
    }

    private fun notifyWindows(title: String, message: String) {
        runCatching {
            if (!java.awt.SystemTray.isSupported()) return
            val icon = trayIcon ?: run {
                val image = java.awt.Toolkit.getDefaultToolkit().getImage(javaClass.getResource("/icon.png"))
                java.awt.TrayIcon(image, "Spowlo").also {
                    java.awt.SystemTray.getSystemTray().add(it)
                    trayIcon = it
                }
            }
            icon.displayMessage(title, message, java.awt.TrayIcon.MessageType.NONE)
        }
    }

    private companion object {
        private const val MAX_CONSOLE = 100_000
        private const val MAX_STORED_LOG = 100_000
        // spotDL only draws this bar for collections larger than four songs.
        private val TOTAL_PROGRESS = Regex("^\\s*Total\\s+\\d+/\\d+\\s+complete.*?(\\d+)%")
        private val YOUTUBE_AUTH_REGEX = Regex(
            "sign in to confirm|cookies are no longer valid",
            RegexOption.IGNORE_CASE,
        )
        private val YOUTUBE_PROVIDERS = setOf("YouTube", "YouTube Music", "Piped")
    }
}

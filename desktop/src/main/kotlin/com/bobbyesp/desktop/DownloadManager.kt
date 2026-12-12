package com.bobbyesp.desktop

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
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val audioExtensions = setOf("mp3", "flac", "ogg", "opus", "m4a", "wav")

    private val _tasks = MutableStateFlow(loadHistory())
    val tasks = _tasks.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null

    fun enqueue(url: String): String? {
        if (!UrlValidator.isDownloadable(url)) return null
        val task = Task(id = UUID.randomUUID().toString(), url = UrlValidator.normalize(url))
        _tasks.update { listOf(task) + it }
        persist()
        startWorker()
        return task.id
    }

    fun enqueueAll(urls: List<String>): Int {
        val known = _tasks.value
            .filterNot { it.status == Status.CANCELED || it.status == Status.ERROR }
            .mapTo(HashSet()) { it.url }
        val tasks = urls.mapNotNull { raw ->
            val url = UrlValidator.normalize(raw)
            if (url in known || !UrlValidator.isDownloadable(url)) return@mapNotNull null
            known += url
            Task(id = UUID.randomUUID().toString(), url = url)
        }
        if (tasks.isEmpty()) return 0
        _tasks.update { tasks + it }
        persist()
        startWorker()
        return tasks.size
    }

    fun cancel(id: String) {
        runtime.cancel(id)
        update(id) { it.copy(status = Status.CANCELED, error = "Canceled") }
        persist()
        startWorker()
    }

    fun retry(id: String) {
        update(id) { it.copy(status = Status.QUEUED, progress = 0f, error = "", console = "") }
        persist()
        startWorker()
    }

    fun remove(id: String) {
        _tasks.update { list -> list.filterNot { it.id == id } }
        persist()
    }

    private fun startWorker() {
        if (worker?.isActive == true) return
        worker = scope.launch {
            while (true) {
                val next = _tasks.value.firstOrNull { it.status == Status.QUEUED } ?: break
                runTask(next)
            }
        }
    }

    private suspend fun runTask(task: Task) {
        val settings = SettingsStore.value
        val metadataFile = File(DesktopConfig.metadataDir, "${task.id}.spotdl")
        try {
            update(task.id) { it.copy(status = Status.FETCHING) }
            val songs = resolveSongs(task.url)
            if (songs.isEmpty()) {
                fail(task.id, "No tracks found for this link.")
                return
            }

            val preview = SpotifyMetadataFetcher.fetchLinkPreview(task.url)
            update(task.id) {
                it.copy(
                    title = preview?.name ?: songs.firstOrNull()?.name ?: task.url,
                    subtitle = preview?.subtitle ?: songs.firstOrNull()?.artist.orEmpty(),
                    artworkUrl = preview?.artworkUrl.orEmpty(),
                    status = Status.DOWNLOADING,
                )
            }

            metadataFile.parentFile?.mkdirs()
            metadataFile.writeText(json.encodeToString(songs))
            val startedAt = System.currentTimeMillis()

            val first = runCatching {
                runtime.execute(
                    request = buildRequest(settings, metadataFile, dontFilter = settings.dontFilter),
                    processId = task.id,
                    callback = { progress, eta, line -> onLine(task.id, progress, eta, line) },
                )
            }

            val result = if (first.isFailure && isNotFound(first.exceptionOrNull()) && !settings.dontFilter) {
                onLine(task.id, 0f, 0L, "Song not found, retrying without result filtering...")
                runCatching {
                    runtime.execute(
                        request = buildRequest(settings, metadataFile, dontFilter = true),
                        processId = task.id,
                        callback = { progress, eta, line -> onLine(task.id, progress, eta, line) },
                    )
                }
            } else {
                first
            }

            result.fold(
                onSuccess = {
                    val files = collectFiles(settings.downloadRoot(), startedAt)
                    update(task.id) {
                        it.copy(status = Status.DONE, progress = 1f, filePaths = files)
                    }
                    persist()
                    notify("Download finished", "${task.title} (${files.size} file(s))")
                },
                onFailure = { error ->
                    if (error is com.bobbyesp.library.util.exceptions.CanceledException) {
                        update(task.id) { it.copy(status = Status.CANCELED) }
                        persist()
                    } else {
                        fail(task.id, error.message ?: "Download failed")
                        notify("Download failed", task.title)
                    }
                },
            )
        } catch (error: Exception) {
            fail(task.id, error.message ?: "Download failed")
        } finally {
            metadataFile.delete()
        }
    }

    private suspend fun resolveSongs(url: String): List<SpotifySong> = when (UrlValidator.classify(url)) {
        UrlValidator.Type.SpotifyTrack ->
            SpotifyMetadataFetcher.fetchTrackFromUrl(url)?.let { listOf(it.toSpotifySong()) }.orEmpty()

        UrlValidator.Type.SpotifyAlbum,
        UrlValidator.Type.SpotifyPlaylist ->
            SpotifyMetadataFetcher.fetchCollectionFromUrl(url)?.songs.orEmpty()

        else -> emptyList()
    }

    private fun buildRequest(
        settings: Settings,
        metadataFile: File,
        dontFilter: Boolean,
    ): SpotDLRequest {
        val template = File(settings.downloadRoot(), settings.outputTemplate()).absolutePath
        return SpotDLRequest().apply {
            addOption("download", metadataFile.absolutePath)
            addOption("--output", template)
            addOption("--format", settings.audioFormat)
            addOption("--bitrate", settings.bitrate)
            addOption("--threads", settings.threads)
            if (settings.proxy.isNotBlank()) addOption("--proxy", settings.proxy)
            if (settings.cookiesFile.isNotBlank()) addOption("--cookie-file", settings.cookiesFile)
            if (dontFilter) addOption("--dont-filter-results")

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
            if (settings.playlistNumbering) addOption("--playlist-numbering")

            if (settings.audioProviders.isNotEmpty()) {
                addOption("--audio")
                if ("YouTube" in settings.audioProviders) addOption("youtube")
                if ("YouTube Music" in settings.audioProviders) addOption("youtube-music")
                if ("Soundcloud" in settings.audioProviders) addOption("soundcloud")
                if ("Bandcamp" in settings.audioProviders) addOption("bandcamp")
                if ("Piped" in settings.audioProviders) addOption("piped")
            }
        }
    }

    private fun onLine(id: String, progress: Float, eta: Long, line: String) {
        update(id) {
            it.copy(
                progress = if (line.contains('%')) progress else it.progress,
                etaSeconds = eta,
                console = appendConsole(it.console, line),
            )
        }
    }

    private fun appendConsole(current: String, line: String): String {
        val next = if (current.isEmpty()) line else "$current\n$line"
        return if (next.length > MAX_CONSOLE) next.takeLast(MAX_CONSOLE) else next
    }

    private fun collectFiles(root: File, startedAt: Long): List<String> = runCatching {
        root.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in audioExtensions }
            .filter { it.lastModified() >= startedAt - 3_000 }
            .map { it.absolutePath }
            .toList()
    }.getOrDefault(emptyList())

    private fun isNotFound(error: Throwable?): Boolean =
        generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .any { it.contains("LookupError") || it.contains("No results found") }

    private fun fail(id: String, message: String) {
        update(id) { it.copy(status = Status.ERROR, error = message) }
        persist()
    }

    private fun loadHistory(): List<Task> = runCatching {
        val file = DesktopConfig.historyFile
        if (!file.isFile) emptyList() else json.decodeFromString<List<Task>>(file.readText())
    }.getOrDefault(emptyList()).map {
        if (it.status == Status.QUEUED || it.status == Status.FETCHING || it.status == Status.DOWNLOADING) {
            it.copy(status = Status.ERROR, error = "Interrupted when Spowlo closed", progress = 0f)
        } else {
            it
        }
    }

    private fun persist() {
        runCatching {
            val file = DesktopConfig.historyFile
            file.parentFile?.mkdirs()
            val stored = _tasks.value.take(MAX_HISTORY).map { it.copy(console = it.console.takeLast(4_000)) }
            file.writeText(json.encodeToString(stored))
        }
    }

    private fun update(id: String, block: (Task) -> Task) {
        _tasks.update { list -> list.map { if (it.id == id) block(it) else it } }
    }

    private fun notify(title: String, message: String) {
        if (!SettingsStore.value.notifyOnFinish) return
        runCatching {
            ProcessBuilder("notify-send", "-a", "Spowlo", title, message).start()
        }
    }

    private companion object {
        private const val MAX_CONSOLE = 100_000
        private const val MAX_HISTORY = 100
    }
}

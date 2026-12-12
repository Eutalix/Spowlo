package com.bobbyesp.desktop

import com.bobbyesp.core.CoreStorage
import com.bobbyesp.core.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class Settings(
    val downloadDir: String = DesktopConfig.defaultDownloadDir.absolutePath,
    val audioFormat: String = "mp3",
    val bitrate: String = "auto",
    val threads: Int = 4,
    val proxy: String = "",
    val cookiesFile: String = "",
    val youtubeCookies: Boolean = false,
    val googleAccountEmail: String = "",
    val dontFilter: Boolean = false,
    val splitByMainArtist: Boolean = false,
    val outputFormat: String = "{artists} - {title}.{output-ext}",
    val audioProviders: List<String> = emptyList(),
    val downloadLyrics: Boolean = true,
    val lyricProviders: List<String> = emptyList(),
    val generateLrc: Boolean = false,
    val skipAlbumArt: Boolean = false,
    val playlistNumbering: Boolean = false,
    val playlistRetainTrackCover: Boolean = false,
    val splitByPlaylist: Boolean = false,
    val preserveOriginalAudio: Boolean = false,
    val useYtMetadata: Boolean = false,
    val sponsorBlock: Boolean = false,
    val onlyVerifiedResults: Boolean = false,
    val skipExplicit: Boolean = false,
    val incognito: Boolean = false,
    val notifyOnFinish: Boolean = true,
    val pythonPath: String = "",
    val ffmpegPath: String = "",
    val spDc: String = "",
    val themeMode: String = "system",
    val seedColor: Long = 0xFF415F76,
    val paletteStyle: Int = 0,
    val artworkColors: Boolean = true,
    val updateFrequency: String = "Daily",
    val lastDependencyUpdate: Long = 0L,
    val librarySort: Int = 0,
    val notificationHintDismissed: Boolean = false,
)

object SettingsStore {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    private val _state = MutableStateFlow(load())
    val state: StateFlow<Settings> = _state.asStateFlow()
    val value: Settings get() = _state.value

    fun update(block: (Settings) -> Settings) {
        val next = block(_state.value)
        _state.value = next
        runCatching {
            DesktopConfig.settingsFile.parentFile?.mkdirs()
            DesktopConfig.settingsFile.writeText(json.encodeToString(Settings.serializer(), next))
        }
    }

    private fun load(): Settings = runCatching {
        val file = DesktopConfig.settingsFile
        if (!file.isFile) {
            Settings()
        } else {
            val text = file.readText()
            val loaded = json.decodeFromString(Settings.serializer(), text)
            if (!text.contains("\"youtubeCookies\"") && loaded.cookiesFile.isNotBlank()) {
                loaded.copy(youtubeCookies = true)
            } else {
                loaded
            }
        }
    }.getOrDefault(Settings())
}

fun Settings.outputTemplate(collectionName: String? = null): String = buildString {
    if (splitByPlaylist && !collectionName.isNullOrBlank()) {
        append(collectionName.toPathSegment())
        append('/')
    }
    if (splitByMainArtist) append("{artist}/")
    append(outputFormat)
}

private fun String.toPathSegment(): String {
    val cleaned = replace(Regex("[\\\\/:*?\"<>|]"), "-").trim()
    return if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") "Playlist" else cleaned
}

fun Settings.dependencyUpdateDue(now: Long = System.currentTimeMillis()): Boolean {
    val interval = when (updateFrequency) {
        "Daily" -> 24L * 60 * 60 * 1000
        "Weekly" -> 7L * 24 * 60 * 60 * 1000
        "Monthly" -> 30L * 24 * 60 * 60 * 1000
        else -> return false
    }
    return lastDependencyUpdate == 0L || now - lastDependencyUpdate >= interval
}

fun Settings.downloadRoot(): File = File(downloadDir).apply { mkdirs() }

class FileKeyValueStore(private val file: File) : KeyValueStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val values = load()

    @Synchronized
    override fun getString(key: String): String? = values[key]

    @Synchronized
    override fun putString(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
        persist()
    }

    @Synchronized
    override fun getLong(key: String): Long = values[key]?.toLongOrNull() ?: 0L

    @Synchronized
    override fun putLong(key: String, value: Long) {
        values[key] = value.toString()
        persist()
    }

    private fun load(): MutableMap<String, String> = runCatching {
        if (file.isFile) json.decodeFromString<Map<String, String>>(file.readText()).toMutableMap()
        else mutableMapOf()
    }.getOrDefault(mutableMapOf())

    private fun persist() {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString<Map<String, String>>(values))
        }
    }
}

fun installCoreStorage() {
    DesktopConfig.ensure()
    CoreStorage.store = FileKeyValueStore(DesktopConfig.coreStoreFile)
}

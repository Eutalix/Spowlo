package com.bobbyesp.desktop

import com.adamratzman.spotify.models.Track
import com.bobbyesp.core.Log
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyWebApi
import com.bobbyesp.spowlo.utils.SpotifyMetadataFetcher
import com.bobbyesp.spowlo.utils.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import org.jaudiotagger.tag.images.Artwork
import java.io.File
import java.security.MessageDigest
import java.sql.Connection
import java.sql.DriverManager

data class DownloadedSong(
    val id: Long = 0,
    val songName: String = "",
    val songAuthor: String = "",
    val songUrl: String = "",
    val thumbnailUrl: String = "",
    val songPath: String = "",
    val songDuration: Double = 0.0,
    val extractor: String = "Spowlo",
    val consoleOutput: String = "",
    val downloadedAt: Long = 0,
) {
    val format: String
        get() = songPath.substringAfterLast('.', "").lowercase().ifBlank { "other" }

    val file: File get() = File(songPath)

    fun exists(): Boolean = songPath.isNotBlank() && file.isFile
}

/** Matches a Spotify track URL against the library, ignoring tracking parameters. */
fun List<DownloadedSong>.findDownloaded(url: String): DownloadedSong? {
    val target = UrlValidator.parseSpotifyLink(url) ?: return null
    return firstOrNull { song ->
        val link = UrlValidator.parseSpotifyLink(song.songUrl) ?: return@firstOrNull false
        link.type == target.type && link.id == target.id
    }
}

fun List<DownloadedSong>.inRoot(root: File): List<DownloadedSong> {
    val base = root.absolutePath.trimEnd(File.separatorChar) + File.separatorChar
    return filter { it.songPath.startsWith(base) }
}

object LibraryStore {

    private val lock = Any()
    private var connection: Connection? = null

    private val _songs = MutableStateFlow<List<DownloadedSong>>(emptyList())
    val songs: StateFlow<List<DownloadedSong>> = _songs.asStateFlow()

    private fun db(): Connection = connection ?: DriverManager.getConnection(
        "jdbc:sqlite:${DesktopConfig.libraryFile.absolutePath}"
    ).also {
        it.createStatement().use { statement ->
            statement.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS downloaded_songs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    song_name TEXT NOT NULL,
                    song_author TEXT NOT NULL,
                    song_url TEXT NOT NULL,
                    thumbnail_url TEXT NOT NULL,
                    song_path TEXT NOT NULL,
                    song_duration REAL NOT NULL DEFAULT 0,
                    extractor TEXT NOT NULL DEFAULT 'Spowlo',
                    console_output TEXT NOT NULL DEFAULT '',
                    downloaded_at INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            statement.executeUpdate(
                "CREATE UNIQUE INDEX IF NOT EXISTS downloaded_songs_path ON downloaded_songs(song_path)"
            )
        }
        connection = it
        it
    }

    init {
        runCatching { Class.forName("org.sqlite.JDBC") }
        runCatching { refresh() }
        runCatching { vacuumIfNeeded() }
    }

    private fun vacuumIfNeeded() = synchronized(lock) {
        val connection = db()
        val pageCount = connection.pragmaLong("page_count")
        val freelist = connection.pragmaLong("freelist_count")
        val pageSize = connection.pragmaLong("page_size")
        if (freelist * pageSize < 2L * 1024 * 1024 || freelist * 2 < pageCount) return
        connection.createStatement().use { it.executeUpdate("VACUUM") }
        Log.i("LibraryStore", "Vacuumed library database")
    }

    private fun Connection.pragmaLong(name: String): Long =
        createStatement().use { statement ->
            statement.executeQuery("PRAGMA $name").use { rows ->
                if (rows.next()) rows.getLong(1) else 0L
            }
        }

    fun refresh() = synchronized(lock) {
        _songs.value = runCatching { queryAll() }.getOrDefault(emptyList())
    }

    fun byId(id: Long): DownloadedSong? = _songs.value.firstOrNull { it.id == id }

    fun hasPath(path: String): Boolean = _songs.value.any { it.songPath == path }

    fun paths(): Set<String> = _songs.value.mapTo(HashSet()) { it.songPath }

    fun insert(song: DownloadedSong): Long = synchronized(lock) {
        val existing = _songs.value.firstOrNull { it.songPath == song.songPath }
        val id = if (existing != null) {
            updateLocked(song.copy(id = existing.id))
            existing.id
        } else {
            insertRow(song)
        }
        refreshLocked()
        id
    }

    fun insertAll(newSongs: List<DownloadedSong>) {
        if (newSongs.isEmpty()) return
        synchronized(lock) {
            val byPath = _songs.value.associateBy { it.songPath }
            runCatching {
                val connection = db()
                connection.autoCommit = false
                try {
                    newSongs.forEach { song ->
                        val existing = byPath[song.songPath]
                        if (existing != null) updateLocked(song.copy(id = existing.id)) else insertRow(song)
                    }
                    connection.commit()
                } catch (error: Exception) {
                    connection.rollback()
                    throw error
                } finally {
                    connection.autoCommit = true
                }
            }
            refreshLocked()
        }
    }

    private fun insertRow(song: DownloadedSong): Long = runCatching {
        db().prepareStatement(
            """
            INSERT INTO downloaded_songs
                (song_name, song_author, song_url, thumbnail_url, song_path,
                 song_duration, extractor, console_output, downloaded_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { statement ->
            statement.setString(1, song.songName)
            statement.setString(2, song.songAuthor)
            statement.setString(3, song.songUrl)
            statement.setString(4, song.thumbnailUrl)
            statement.setString(5, song.songPath)
            statement.setDouble(6, song.songDuration)
            statement.setString(7, song.extractor)
            statement.setString(8, song.consoleOutput)
            statement.setLong(9, song.downloadedAt)
            statement.executeUpdate()
        }
        db().createStatement().use { statement ->
            statement.executeQuery("SELECT last_insert_rowid()").use { rows ->
                if (rows.next()) rows.getLong(1) else 0L
            }
        }
    }.getOrDefault(0L)

    fun update(song: DownloadedSong) = synchronized(lock) {
        updateLocked(song)
        refreshLocked()
    }

    fun delete(ids: Collection<Long>, deleteFile: Boolean) {
        if (ids.isEmpty()) return
        val targets = _songs.value.filter { it.id in ids }
        if (deleteFile) {
            targets.forEach { song -> runCatching { song.file.delete() } }
        }
        synchronized(lock) {
            runCatching {
                db().prepareStatement("DELETE FROM downloaded_songs WHERE id = ?").use { statement ->
                    ids.forEach { id ->
                        statement.setLong(1, id)
                        statement.addBatch()
                    }
                    statement.executeBatch()
                }
            }
            refreshLocked()
        }
    }

    private fun updateLocked(song: DownloadedSong) {
        if (song.id <= 0) return
        runCatching {
            db().prepareStatement(
                """
                UPDATE downloaded_songs SET
                    song_name = ?, song_author = ?, song_url = ?, thumbnail_url = ?,
                    song_path = ?, song_duration = ?, extractor = ?, console_output = ?,
                    downloaded_at = ?
                WHERE id = ?
                """.trimIndent()
            ).use { statement ->
                statement.setString(1, song.songName)
                statement.setString(2, song.songAuthor)
                statement.setString(3, song.songUrl)
                statement.setString(4, song.thumbnailUrl)
                statement.setString(5, song.songPath)
                statement.setDouble(6, song.songDuration)
                statement.setString(7, song.extractor)
                statement.setString(8, song.consoleOutput)
                statement.setLong(9, song.downloadedAt)
                statement.setLong(10, song.id)
                statement.executeUpdate()
            }
        }
    }

    private fun refreshLocked() {
        _songs.value = runCatching { queryAll() }.getOrDefault(_songs.value)
    }

    private fun queryAll(): List<DownloadedSong> {
        db().createStatement().use { statement ->
            statement.executeQuery("SELECT * FROM downloaded_songs ORDER BY downloaded_at DESC, id DESC")
                .use { rows ->
                    return buildList {
                        while (rows.next()) {
                            add(
                                DownloadedSong(
                                    id = rows.getLong("id"),
                                    songName = rows.getString("song_name"),
                                    songAuthor = rows.getString("song_author"),
                                    songUrl = rows.getString("song_url"),
                                    thumbnailUrl = rows.getString("thumbnail_url"),
                                    songPath = rows.getString("song_path"),
                                    songDuration = rows.getDouble("song_duration"),
                                    extractor = rows.getString("extractor"),
                                    consoleOutput = rows.getString("console_output"),
                                    downloadedAt = rows.getLong("downloaded_at"),
                                )
                            )
                        }
                    }
                }
        }
    }
}

/** Adds audio files that already exist in the download folder to the library. */
object LibraryImporter {

    private const val IMPORTED_EXTRACTOR = "Imported"
    private const val SPOWLO_EXTRACTOR = "Spowlo"
    private const val MARKER = "SPOWLO"
    private const val M4A_MARKER = "----:com.apple.iTunes:SPOWLO"
    private const val URL = "WOAS"
    private const val M4A_URL = "----:com.apple.iTunes:WOAS"

    private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "m4v", "aac", "opus", "ogg", "flac", "wav")
    private val SPOTIFY_TRACK_URL = Regex("https?://open\\.spotify\\.com/track/[A-Za-z0-9]+")

    init {
        runCatching { java.util.logging.Logger.getLogger("org.jaudiotagger").level = java.util.logging.Level.OFF }
    }

    suspend fun importExistingFiles(root: File = SettingsStore.value.downloadRoot()): Int =
        withContext(Dispatchers.IO) {
            if (!root.isDirectory) return@withContext 0
            val existing = LibraryStore.paths()
            val files = root.walkTopDown()
                .filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in AUDIO_EXTENSIONS }
                .filterNot { it.absolutePath in existing }
                .toList()
            LibraryStore.insertAll(files.map(::readSong).filter { it.songName.isNotBlank() })
            files.size
        }

    fun readSong(file: File): DownloadedSong {
        val tags = readTags(file)
        val (nameArtist, nameTitle) = parseFileName(file.name)
        val name = tags.title.ifBlank { nameTitle }.ifBlank { file.name }
        val author = tags.artist.ifBlank { nameArtist }
        return DownloadedSong(
            songName = name,
            songAuthor = author,
            songUrl = tags.spotifyUrl,
            thumbnailUrl = tags.artworkUrl,
            songPath = file.absolutePath,
            songDuration = tags.duration,
            extractor = if (tags.taggedBySpowlo) SPOWLO_EXTRACTOR else IMPORTED_EXTRACTOR,
            downloadedAt = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
        )
    }

    private data class Tags(
        val title: String = "",
        val artist: String = "",
        val spotifyUrl: String = "",
        val artworkUrl: String = "",
        val taggedBySpowlo: Boolean = false,
        val duration: Double = 0.0,
    )

    private fun readTags(file: File): Tags = runCatching {
        val audio = AudioFileIO.read(file)
        val duration = audio.audioHeader?.trackLength?.toDouble() ?: 0.0
        val tag = audio.tag ?: return@runCatching Tags(duration = duration)
        val tagged = hasSpowloMarker(tag)
        val artwork = runCatching { tag.firstArtwork }.getOrNull()
        Tags(
            title = tag.getFirst(FieldKey.TITLE).trim(),
            artist = tag.getFirst(FieldKey.ARTIST).trim(),
            spotifyUrl = spotifyTrackUrl(tag),
            artworkUrl = if (tagged) cacheArtwork(file, artwork) else "",
            taggedBySpowlo = tagged,
            duration = duration,
        )
    }.getOrDefault(Tags())

    private fun hasSpowloMarker(tag: Tag): Boolean {
        if (tag.getFirst(MARKER).isNotBlank()) return true
        if (tag.getFirst(M4A_MARKER).isNotBlank()) return true
        return tag.getFields("TXXX").any { field ->
            val body = (field as? AbstractID3v2Frame)?.body as? FrameBodyTXXX
            body?.description == MARKER && body.text.isNotBlank()
        }
    }

    private fun spotifyTrackUrl(tag: Tag): String {
        val raw = tag.getFirst(URL).ifBlank { tag.getFirst(M4A_URL) }
        return SPOTIFY_TRACK_URL.find(raw)?.value.orEmpty()
    }

    fun pruneArtworkCache(maxAgeMs: Long = 60 * 60 * 1000L) {
        val directory = File(DesktopConfig.cacheDir, "imported-artwork")
        if (!directory.isDirectory) return
        val referenced = LibraryStore.songs.value
            .map { it.thumbnailUrl.substringAfterLast('/') }
            .toHashSet()
        val cutoff = System.currentTimeMillis() - maxAgeMs
        directory.listFiles()?.forEach { file ->
            if (file.name !in referenced && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    private fun cacheArtwork(file: File, artwork: Artwork?): String {
        val bytes = artwork?.binaryData ?: return ""
        if (bytes.isEmpty()) return ""
        return runCatching {
            val directory = File(DesktopConfig.cacheDir, "imported-artwork")
            if (!directory.isDirectory && !directory.mkdirs()) return ""
            val extension = if (artwork.mimeType?.contains("png", true) == true) "png" else "jpg"
            val target = File(directory, "${file.absolutePath.sha256()}.$extension")
            if (target.length() != bytes.size.toLong()) target.writeBytes(bytes)
            target.toURI().toString()
        }.getOrDefault("")
    }

    private fun String.sha256(): String =
        MessageDigest.getInstance("SHA-256")
            .digest(toByteArray())
            .joinToString("") { "%02x".format(it) }

    private fun parseFileName(fileName: String): Pair<String, String> {
        val base = fileName.substringBeforeLast('.', fileName).trim()
        val separator = base.indexOf(" - ")
        return if (separator > 0) {
            base.substring(0, separator).trim() to base.substring(separator + 3).trim()
        } else {
            "" to base
        }
    }
}

/** Finds the Spotify track behind a library entry, by URL or by searching title and artist. */
object LibraryMatcher {

    private val BRACKETS = Regex("\\([^)]*\\)|\\[[^]]*]")
    private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")
    private val MULTIPLE_SPACES = Regex("\\s+")
    private const val MIN_SCORE = 4

    suspend fun findTrack(song: DownloadedSong): Track? {
        if (song.songUrl.isNotBlank()) {
            SpotifyMetadataFetcher.fetchTrackFromUrl(song.songUrl)?.let { return it }
        }
        if (song.songName.isBlank()) return null
        val queries = buildList {
            add(listOf(song.songAuthor.trim(), song.songName.trim()).filter { it.isNotBlank() }.joinToString(" "))
            if (song.songAuthor.isNotBlank()) add(song.songName.trim())
        }.distinct()
        for (query in queries) {
            val match = runCatching { SpotifyWebApi.searchTracks(query, 10, 0).items }
                .getOrDefault(emptyList())
                .map { it to score(song, it) }
                .filter { it.second >= MIN_SCORE }
                .maxByOrNull { it.second }
                ?.first
            if (match != null) return match
        }
        return null
    }

    private fun score(song: DownloadedSong, track: Track): Int {
        val title = normalize(song.songName)
        val trackTitle = normalize(track.name)
        val titleScore = when {
            title.isBlank() || trackTitle.isBlank() -> 0
            title == trackTitle -> 4
            title.contains(trackTitle) || trackTitle.contains(title) -> 2
            else -> 0
        }
        if (titleScore == 0) return 0
        val artistScore = when {
            song.songAuthor.isBlank() -> 1
            artistMatches(song.songAuthor, track) -> 2
            else -> 0
        }
        if (artistScore == 0) return 0
        return titleScore + artistScore + durationScore(song.songDuration, track.durationMs)
    }

    private fun durationScore(duration: Double, durationMs: Int): Int {
        if (duration <= 0.0 || durationMs <= 0) return 0
        val difference = kotlin.math.abs(duration - durationMs / 1000.0)
        return when {
            difference <= 3 -> 2
            difference <= 10 -> 1
            else -> 0
        }
    }

    private fun artistMatches(author: String, track: Track): Boolean {
        val query = normalize(author)
        if (query.isBlank()) return true
        return track.artists.any { artist ->
            val name = normalize(artist.name)
            name.isNotBlank() && (query == name || query.contains(name) || name.contains(query))
        }
    }

    private fun normalize(value: String): String = value
        .lowercase()
        .replace(BRACKETS, " ")
        .replace(NON_ALPHANUMERIC, " ")
        .trim()
        .replace(MULTIPLE_SPACES, " ")
}

fun DownloadedSong.withTrackFields(track: Track): DownloadedSong = copy(
    songName = track.name.ifBlank { songName },
    songAuthor = track.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() } ?: songAuthor,
    songUrl = track.externalUrls.spotify ?: "https://open.spotify.com/track/${track.id}",
    thumbnailUrl = track.album.images?.firstOrNull()?.url?.takeIf { it.isNotBlank() } ?: thumbnailUrl,
    songDuration = track.durationMs / 1000.0,
)

enum class ExportFormat(val extension: String) {
    M3U("m3u"),
    CSV("csv"),
}

object LibraryExporter {

    fun build(songs: List<DownloadedSong>, format: ExportFormat): String = when (format) {
        ExportFormat.M3U -> buildString {
            appendLine("#EXTM3U")
            songs.forEach { song ->
                appendLine("#EXTINF:${song.songDuration.toInt()},${song.songAuthor} - ${song.songName}")
                appendLine(song.songPath)
            }
        }

        ExportFormat.CSV -> buildString {
            appendLine("title,artist,duration_seconds,url,downloaded_at,path")
            songs.forEach { song ->
                appendLine(
                    listOf(
                        song.songName,
                        song.songAuthor,
                        song.songDuration.toInt().toString(),
                        song.songUrl,
                        if (song.downloadedAt <= 0L) "" else java.time.Instant.ofEpochMilli(song.downloadedAt).toString(),
                        song.songPath,
                    ).joinToString(",") { escape(it) }
                )
            }
        }
    }

    fun suggestedName(format: ExportFormat): String {
        val stamp = java.time.LocalDate.now().toString()
        return "spowlo-downloads-$stamp.${format.extension}"
    }

    private fun escape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
}

package com.bobbyesp.desktop

import com.bobbyesp.core.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.File
import java.sql.DriverManager
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Spotify blocks its login page inside embedded web views, so sign-in happens in the user's own
 * default browser, started with a throwaway profile that is deleted once the session is captured.
 */
object SpotifyBrowserLogin {
    private const val TAG = "SpotifyLogin"
    private const val LOGIN_URL =
        "https://accounts.spotify.com/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
    private const val TIMEOUT_MS = 10 * 60 * 1000L
    private const val POLL_MS = 900L

    suspend fun signIn(onBrowser: (String) -> Unit): String? = withContext(Dispatchers.IO) {
        val browser = detect() ?: return@withContext null
        onBrowser(browser.label)
        try {
            browser.launch()
            when (browser.family) {
                Family.CHROMIUM -> browser.awaitChromiumCookie()
                Family.FIREFOX -> browser.awaitFirefoxCookie()
            }
        } finally {
            browser.close()
        }
    }

    private fun detect(): Browser? {
        defaultBrowser()?.let { return it }
        // Fall back to whichever well-known browser the desktop does not advertise.
        listOf("chromium", "google-chrome", "google-chrome-stable", "brave-browser", "firefox")
            .firstNotNullOfOrNull { pathOf(it) }
            ?.let { return browserFor(listOf(it)) }
        return null
    }

    private fun defaultBrowser(): Browser? {
        val desktopId = runCatching {
            val process = ProcessBuilder("xdg-settings", "get", "default-web-browser")
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText().trim()
            process.waitFor(3, TimeUnit.SECONDS)
            output.takeIf { it.isNotBlank() && it != "none" }
        }.getOrNull() ?: return null

        val home = File(System.getProperty("user.home"))
        val desktopFile = listOf(
            File(home, ".local/share/applications/$desktopId"),
            File("/usr/share/applications/$desktopId"),
            File("/var/lib/flatpak/exports/share/applications/$desktopId"),
            File(home, ".local/share/flatpak/exports/share/applications/$desktopId"),
        ).firstOrNull { it.isFile } ?: return null

        val exec = desktopFile.readLines()
            .firstOrNull { it.startsWith("Exec=") }
            ?.removePrefix("Exec=")
            ?: return null
        val command = exec.split(' ').filter { it.isNotBlank() && !it.startsWith("%") }
        return browserFor(command)
    }

    private fun browserFor(command: List<String>): Browser? {
        if (command.isEmpty()) return null
        val flatpakIndex = command.indexOf("flatpak")
        val flatpakId = if (flatpakIndex >= 0) {
            command.drop(flatpakIndex + 1)
                .dropWhile { it == "run" || it.startsWith("-") }
                .firstOrNull()
        } else {
            null
        }
        val identity = (flatpakId ?: command.first().substringAfterLast('/')).lowercase()
        val base = if (flatpakIndex >= 0 && flatpakId != null) {
            listOf(command[flatpakIndex], "run", flatpakId)
        } else {
            listOf(command.first())
        }

        return when {
            "firefox" in identity -> Browser(
                label = "Firefox",
                family = Family.FIREFOX,
                command = base,
                profile = throwawayProfile(flatpakId, "firefox"),
            )

            listOf("chrome", "chromium", "brave", "edge", "vivaldi", "opera", "yandex")
                .any { it in identity } -> Browser(
                label = browserName(identity),
                family = Family.CHROMIUM,
                command = base,
                profile = throwawayProfile(flatpakId, "chromium"),
            )

            else -> null
        }
    }

    private fun browserName(identity: String): String = when {
        "brave" in identity -> "Brave"
        "edge" in identity -> "Edge"
        "vivaldi" in identity -> "Vivaldi"
        "opera" in identity -> "Opera"
        "yandex" in identity -> "Yandex"
        "chromium" in identity -> "Chromium"
        else -> "Chrome"
    }

    private fun throwawayProfile(flatpakId: String?, family: String): File {
        val home = File(System.getProperty("user.home"))
        val base = if (flatpakId != null) {
            File(home, ".var/app/$flatpakId")
        } else {
            DesktopConfig.cacheDir
        }
        base.listFiles()?.filter { it.name.startsWith("login-") }?.forEach { it.deleteRecursively() }
        return File(base, "login-$family-${UUID.randomUUID()}")
    }

    private fun pathOf(name: String): String? = System.getenv("PATH")
        ?.split(File.pathSeparatorChar)
        ?.asSequence()
        ?.map { File(it, name) }
        ?.firstOrNull { it.isFile && it.canExecute() }
        ?.absolutePath

    private enum class Family { CHROMIUM, FIREFOX }

    private class Browser(
        val label: String,
        val family: Family,
        private val command: List<String>,
        val profile: File,
    ) {
        private var process: Process? = null
        private val devtoolsUrl = CompletableFuture<String>()

        fun launch() {
            profile.mkdirs()
            val args = if (family == Family.CHROMIUM) {
                listOf(
                    "--user-data-dir=${profile.absolutePath}",
                    "--remote-debugging-port=0",
                    "--no-first-run",
                    "--no-default-browser-check",
                    "--new-window",
                    LOGIN_URL,
                )
            } else {
                listOf("--no-remote", "--new-instance", "--profile", profile.absolutePath, LOGIN_URL)
            }
            val started = ProcessBuilder(command + args)
                .redirectErrorStream(true)
                .start()
            process = started

            Thread({
                runCatching {
                    started.inputStream.bufferedReader().forEachLine { line ->
                        if (!devtoolsUrl.isDone) {
                            Regex("DevTools listening on (ws://\\S+)").find(line)
                                ?.let { devtoolsUrl.complete(it.groupValues[1]) }
                        }
                    }
                }
                if (!devtoolsUrl.isDone) devtoolsUrl.completeExceptionally(IllegalStateException("closed"))
            }, "spotify-login-output").apply { isDaemon = true }.start()
        }

        suspend fun awaitChromiumCookie(): String? {
            val url = runCatching { devtoolsUrl.get(25, TimeUnit.SECONDS) }.getOrNull() ?: return null
            val cdp = Cdp(url)
            if (!cdp.open()) return null
            try {
                val deadline = System.currentTimeMillis() + TIMEOUT_MS
                while (System.currentTimeMillis() < deadline) {
                    coroutineContext.ensureActive()
                    cdp.cookie("sp_dc")?.let { return it }
                    if (process?.isAlive == false) return cdp.cookie("sp_dc")
                    Thread.sleep(POLL_MS)
                }
                return null
            } finally {
                cdp.close()
            }
        }

        suspend fun awaitFirefoxCookie(): String? {
            val deadline = System.currentTimeMillis() + TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                coroutineContext.ensureActive()
                readFirefoxCookie(profile)?.let { return it }
                if (process?.isAlive == false) return readFirefoxCookie(profile)
                Thread.sleep(POLL_MS)
            }
            return null
        }

        fun close() {
            runCatching {
                process?.let { started ->
                    started.descendants().forEach { it.destroy() }
                    started.destroy()
                    if (!started.waitFor(3, TimeUnit.SECONDS)) {
                        started.descendants().forEach { it.destroyForcibly() }
                        started.destroyForcibly()
                    }
                }
                killRemaining()
                Thread.sleep(250)
                killRemaining()
            }
            profile.deleteRecursively()
        }

        private fun killRemaining() {
            ProcessHandle.allProcesses()
                .filter { it.info().commandLine().orElse("").contains(profile.absolutePath) }
                .forEach { it.destroy() }
        }
    }

    private fun readFirefoxCookie(profile: File): String? {
        val database = File(profile, "cookies.sqlite")
        if (!database.isFile) return null
        val temp = File(DesktopConfig.cacheDir, "cookies-${UUID.randomUUID()}")
        temp.mkdirs()
        return try {
            val copy = File(temp, "cookies.sqlite")
            database.copyTo(copy, overwrite = true)
            listOf("-wal", "-shm").forEach { suffix ->
                File(database.path + suffix).takeIf { it.isFile }
                    ?.copyTo(File(copy.path + suffix), overwrite = true)
            }
            DriverManager.getConnection("jdbc:sqlite:${copy.absolutePath}").use { connection ->
                connection.prepareStatement(
                    "SELECT value FROM moz_cookies WHERE name = 'sp_dc' ORDER BY expiry DESC LIMIT 1"
                ).use { statement ->
                    statement.executeQuery().use { rows ->
                        if (rows.next()) rows.getString(1)?.takeIf { it.isNotBlank() } else null
                    }
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "could not read the browser profile: ${error.message}")
            null
        } finally {
            temp.deleteRecursively()
        }
    }

    private class Cdp(private val url: String) {
        private val client = OkHttpClient.Builder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
        private val pending = ConcurrentHashMap<Int, CompletableFuture<JsonObject?>>()
        private val ids = AtomicInteger()
        private var socket: WebSocket? = null

        fun open(): Boolean {
            val opened = CompletableFuture<Boolean>()
            socket = client.newWebSocket(
                Request.Builder().url(url).build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        opened.complete(true)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        opened.complete(false)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val message = runCatching {
                            Json.parseToJsonElement(text).jsonObject
                        }.getOrNull() ?: return
                        val id = message["id"]?.jsonPrimitive?.int ?: return
                        pending.remove(id)?.complete(message["result"]?.jsonObject)
                    }
                },
            )
            return runCatching { opened.get(10, TimeUnit.SECONDS) }.getOrDefault(false)
        }

        fun cookie(name: String): String? {
            val targets = call("Target.getTargets")
                ?.get("targetInfos")?.jsonArray
                ?.map { it.jsonObject }
                ?.filter { it["type"]?.jsonPrimitive?.content == "page" }
                ?: return null
            for (target in targets) {
                val pageUrl = target["url"]?.jsonPrimitive?.content.orEmpty()
                if (!pageUrl.contains("spotify.com")) continue
                val targetId = target["targetId"]?.jsonPrimitive?.content ?: continue
                val attached = call(
                    "Target.attachToTarget",
                    buildJsonObject {
                        put("targetId", targetId)
                        put("flatten", true)
                    },
                ) ?: continue
                val session = attached["sessionId"]?.jsonPrimitive?.content ?: continue
                try {
                    val cookies = call("Storage.getCookies", null, session)
                        ?.get("cookies")?.jsonArray
                        ?: continue
                    cookies.firstNotNullOfOrNull { entry ->
                        val cookie = entry.jsonObject
                        val cookieName = cookie["name"]?.jsonPrimitive?.content
                        val domain = cookie["domain"]?.jsonPrimitive?.content.orEmpty()
                        val value = cookie["value"]?.jsonPrimitive?.content
                        if (cookieName == name && domain.contains("spotify.com") && !value.isNullOrBlank()) {
                            value
                        } else {
                            null
                        }
                    }?.let { return it }
                } finally {
                    call("Target.detachFromTarget", buildJsonObject { put("sessionId", session) })
                }
            }
            return null
        }

        private fun call(method: String, params: JsonObject? = null, sessionId: String? = null): JsonObject? {
            val socket = socket ?: return null
            val id = ids.incrementAndGet()
            val future = CompletableFuture<JsonObject?>()
            pending[id] = future
            val payload = buildJsonObject {
                put("id", id)
                put("method", method)
                put("params", params ?: buildJsonObject { })
                if (sessionId != null) put("sessionId", sessionId)
            }
            socket.send(payload.toString())
            return runCatching { future.get(10, TimeUnit.SECONDS) }.getOrNull()
        }

        fun close() {
            socket?.close(1000, null)
            client.dispatcher.executorService.shutdown()
        }
    }
}

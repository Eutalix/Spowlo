package com.bobbyesp.desktop

import com.bobbyesp.core.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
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
import java.nio.file.Files
import java.sql.DriverManager
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

internal enum class BrowserFamily { CHROMIUM, FIREFOX }

internal data class InstalledBrowser(
    val label: String,
    val family: BrowserFamily,
    val command: List<String>,
    val flatpakId: String?,
)

internal data class BrowserCookie(
    val domain: String,
    val name: String,
    val value: String,
    val path: String,
    val secure: Boolean,
    val httpOnly: Boolean,
    val expires: Long,
)

internal data class BrowserSignInResult(
    val cookies: List<BrowserCookie>,
    val email: String?,
)

internal interface DebugSession : AutoCloseable {
    fun open(): Boolean
    fun cookies(): List<BrowserCookie>
    fun email(): String?
}

private const val TAG = "BrowserLogin"
private const val ACCOUNT_URL = "https://myaccount.google.com/"
private const val LOGIN_TIMEOUT_MS = 10 * 60 * 1000L
private const val POLL_MS = 900L
private const val SAVE_GRACE_MS = 1_800L
private const val ACCOUNT_TIMEOUT_MS = 20_000L
private const val REQUEST_TIMEOUT_SECONDS = 15L
private const val DEBUG_URL_TIMEOUT_SECONDS = 30L

private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

private val YOUTUBE_DOMAINS = listOf(
    "youtube.com",
    "youtube-nocookie.com",
    "googlevideo.com",
    "google.com",
)

internal fun BrowserCookie.isYoutubeCookie(): Boolean {
    val host = domain.removePrefix(".")
    return YOUTUBE_DOMAINS.any { host == it || host.endsWith(".$it") }
}

internal fun BrowserCookie.isGoogleAuthCookie(): Boolean {
    val host = domain.removePrefix(".")
    val google = host == "google.com" || host.endsWith(".google.com")
    return google && name in setOf("SAPISID", "__Secure-1PSID", "__Secure-3PSID")
}

internal fun BrowserCookie.toNetscapeLine(): String {
    val includeSubdomains = if (domain.startsWith(".")) "TRUE" else "FALSE"
    val expires = if (this.expires <= 0L) 0L else this.expires
    val prefix = if (httpOnly) "#HttpOnly_" else ""
    return "$prefix$domain\t$includeSubdomains\t$path\t${if (secure) "TRUE" else "FALSE"}\t$expires\t$name\t$value"
}

internal object BrowserDetector {

    fun detect(): InstalledBrowser? {
        if (DesktopConfig.isWindows) return windowsBrowsers().firstOrNull()
        defaultBrowser()?.let { return it }
        val names = listOf(
            "chromium",
            "chromium-browser",
            "google-chrome",
            "google-chrome-stable",
            "google-chrome-beta",
            "google-chrome-unstable",
            "brave-browser",
            "brave",
            "helium",
            "microsoft-edge-stable",
            "vivaldi-stable",
            "firefox",
            "firefox-developer-edition",
            "librewolf",
            "waterfox",
        )
        names.firstNotNullOfOrNull { name -> pathOf(name)?.let { browserFor(listOf(it)) } }
            ?.let { return it }
        return null
    }

    private fun defaultBrowser(): InstalledBrowser? {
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
        val command = exec
            .split(' ')
            .map { it.trim('"', '\'') }
            .filter { it.isNotBlank() && !it.startsWith("%") }
        return browserFor(command)
    }

    private fun browserFor(command: List<String>): InstalledBrowser? {
        if (command.isEmpty()) return null
        val flatpakIndex = command.indexOfFirst { it.substringAfterLast('/') == "flatpak" }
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
            listOf("firefox", "librewolf", "waterfox", "floorp").any { it in identity } ->
                InstalledBrowser(
                    label = when {
                        "librewolf" in identity -> "LibreWolf"
                        "waterfox" in identity -> "Waterfox"
                        "floorp" in identity -> "Floorp"
                        else -> "Firefox"
                    },
                    family = BrowserFamily.FIREFOX,
                    command = base,
                    flatpakId = flatpakId,
                )

            listOf("chrome", "chromium", "brave", "edge", "helium", "vivaldi", "opera", "yandex")
                .any { it in identity } -> InstalledBrowser(
                label = browserName(identity),
                family = BrowserFamily.CHROMIUM,
                command = base,
                flatpakId = flatpakId,
            )

            else -> null
        }
    }

    private fun browserName(identity: String): String = when {
        "brave" in identity -> "Brave"
        "edge" in identity -> "Microsoft Edge"
        "helium" in identity -> "Helium"
        "vivaldi" in identity -> "Vivaldi"
        "opera" in identity -> "Opera"
        "yandex" in identity -> "Yandex"
        "chromium" in identity -> "Chromium"
        else -> "Chrome"
    }

    private fun pathOf(name: String): String? = System.getenv("PATH")
        ?.split(File.pathSeparatorChar)
        ?.asSequence()
        ?.map { File(it, name) }
        ?.firstOrNull { it.isFile && it.canExecute() }
        ?.absolutePath

    private fun windowsBrowsers(): List<InstalledBrowser> {
        val default = windowsDefaultBrowser()
        val roots = listOfNotNull(
            System.getenv("ProgramFiles"),
            System.getenv("ProgramFiles(x86)"),
            System.getenv("LOCALAPPDATA"),
        )
        val relatives = listOf(
            "Microsoft\\Edge\\Application\\msedge.exe",
            "Google\\Chrome\\Application\\chrome.exe",
            "BraveSoftware\\Brave-Browser\\Application\\brave.exe",
            "imput\\Helium\\Application\\chrome.exe",
            "imput\\Helium\\Application\\helium.exe",
            "Mozilla Firefox\\firefox.exe",
        )
        return buildList {
            default?.let(::add)
            addAll(
                roots.asSequence()
                    .flatMap { root -> relatives.asSequence().map { File(root, it) } }
                    .filter { it.isFile }
                    .mapNotNull { browserFor(listOf(it.absolutePath)) },
            )
        }.distinctBy { it.label }
    }

    private fun windowsDefaultBrowser(): InstalledBrowser? {
        val progId = regQuery(
            "HKCU\\Software\\Microsoft\\Windows\\Shell\\Associations\\UrlAssociations\\https\\UserChoice",
            "ProgId",
        ) ?: return null
        val command = regQuery("HKEY_CLASSES_ROOT\\$progId\\shell\\open\\command", null) ?: return null
        val executable = command.substringAfter('"').substringBefore('"')
            .takeIf { it.isNotBlank() }
            ?: command.substringBefore(' ')
        val file = File(executable)
        if (!file.isFile) return null
        return browserFor(listOf(file.absolutePath))
    }

    private fun regQuery(key: String, value: String?): String? = runCatching {
        val command = mutableListOf("reg", "query", key)
        if (value == null) command += "/ve" else command += listOf("/v", value)
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.readBytes().toString(Charsets.ISO_8859_1)
        if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) return@runCatching null
        output.lineSequence()
            .firstOrNull { line ->
                line.contains("REG_SZ") && (value == null || line.trim().startsWith(value))
            }
            ?.substringAfter("REG_SZ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

internal object BrowserProfiles {
    private val home = File(System.getProperty("user.home"))

    fun profile(browser: InstalledBrowser, service: String): File =
        File(baseDir(browser), "$service-${browser.family.name.lowercase()}")

    fun exists(browser: InstalledBrowser, service: String): Boolean =
        profile(browser, service).isDirectory

    fun clear(service: String) {
        bases().forEach { base ->
            base.listFiles()
                ?.filter { it.name.startsWith("$service-") }
                ?.forEach { dir ->
                    BrowserProcess.killProfileProcesses(dir)
                    dir.deleteRecursively()
                }
        }
    }

    fun pruneCaches() {
        bases().forEach { base ->
            base.listFiles()
                ?.filter { it.isDirectory }
                ?.forEach { dir ->
                    BrowserCache.familyOf(dir)?.let { family ->
                        BrowserCache.prepare(family, dir)
                        BrowserCache.prune(family, dir)
                    }
                }
        }
    }

    private fun baseDir(browser: InstalledBrowser): File =
        if (browser.flatpakId != null) {
            File(home, ".var/app/${browser.flatpakId}/spowlo/browser")
        } else {
            File(DesktopConfig.dataDir, "browser")
        }

    private fun bases(): List<File> {
        val bases = mutableListOf(File(DesktopConfig.dataDir, "browser"))
        File(home, ".var/app").listFiles()?.forEach { app ->
            File(app, "spowlo/browser").takeIf { it.isDirectory }?.let { bases += it }
        }
        return bases.distinct()
    }
}

private object StoredCookies {

    fun signature(
        browser: InstalledBrowser,
        profile: File,
        names: Set<String>,
    ): String? {
        val database = when (browser.family) {
            BrowserFamily.CHROMIUM -> listOf(
                File(profile, "Default/Network/Cookies"),
                File(profile, "Default/Cookies"),
            ).firstOrNull { it.isFile }

            BrowserFamily.FIREFOX -> File(profile, "cookies.sqlite").takeIf { it.isFile }
        } ?: return null
        val temporary = runCatching { Files.createTempDirectory("spowlo-cookies").toFile() }
            .getOrNull() ?: return null
        return try {
            val copy = File(temporary, database.name)
            database.copyTo(copy, overwrite = true)
            listOf("-journal", "-wal", "-shm").forEach { suffix ->
                File("${database.path}$suffix").takeIf { it.isFile }
                    ?.copyTo(File("${copy.path}$suffix"), overwrite = true)
            }
            DriverManager.getConnection("jdbc:sqlite:${copy.absolutePath}").use { connection ->
                val table = if (browser.family == BrowserFamily.CHROMIUM) "cookies" else "moz_cookies"
                val value = if (browser.family == BrowserFamily.CHROMIUM) {
                    "coalesce(hex(encrypted_value), '') || value"
                } else {
                    "value"
                }
                val placeholders = names.joinToString(",") { "?" }
                connection.prepareStatement(
                    "select name, $value from $table where name in ($placeholders) order by name",
                ).use { statement ->
                    names.forEachIndexed { index, name -> statement.setString(index + 1, name) }
                    statement.executeQuery().use { rows ->
                        buildString {
                            while (rows.next()) {
                                append(rows.getString(1)).append('=')
                                append(rows.getString(2).orEmpty()).append('\n')
                            }
                        }
                    }
                }
            }
        } catch (error: Exception) {
            null
        } finally {
            temporary.deleteRecursively()
        }
    }
}

internal object BrowserEngine {

    suspend fun signIn(
        service: String,
        loginUrl: String,
        forceOpen: Boolean,
        authCookieNames: Set<String>,
        onBrowser: (String) -> Unit,
        wantsEmail: Boolean,
        isSignedIn: (List<BrowserCookie>) -> Boolean,
    ): BrowserSignInResult? = withContext(Dispatchers.IO) {
        val browser = BrowserDetector.detect() ?: run {
            Log.w(TAG, "No supported browser found")
            return@withContext null
        }
        onBrowser(browser.label)
        val profile = BrowserProfiles.profile(browser, service)

        if (!forceOpen && profile.isDirectory) {
            snapshot(browser, profile, wantsEmail)?.takeIf { isSignedIn(it.cookies) }?.let {
                return@withContext it
            }
        }

        val before = StoredCookies.signature(browser, profile, authCookieNames)
        val process = BrowserProcess(browser, profile, headless = false, url = loginUrl)
        if (!process.launch()) {
            Log.w(TAG, "Could not start ${browser.label}")
            return@withContext null
        }
        try {
            val deadline = System.currentTimeMillis() + LOGIN_TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                coroutineContext.ensureActive()
                val current = StoredCookies.signature(browser, profile, authCookieNames)
                if (current != null && current.isNotEmpty() && current != before) {
                    Thread.sleep(SAVE_GRACE_MS)
                    process.close()
                    return@withContext snapshot(browser, profile, wantsEmail)
                        ?.takeIf { isSignedIn(it.cookies) }
                }
                if (!process.isAlive()) {
                    return@withContext snapshot(browser, profile, wantsEmail)
                        ?.takeIf { isSignedIn(it.cookies) }
                }
                Thread.sleep(POLL_MS)
            }
            null
        } finally {
            process.close()
        }
    }

    suspend fun detectAccount(service: String): String? = withContext(Dispatchers.IO) {
        val browser = BrowserDetector.detect() ?: return@withContext null
        val profile = BrowserProfiles.profile(browser, service)
        if (!profile.isDirectory) return@withContext null
        snapshot(browser, profile, wantsEmail = true)?.email
    }

    private fun snapshot(
        browser: InstalledBrowser,
        profile: File,
        wantsEmail: Boolean,
    ): BrowserSignInResult? {
        val process = BrowserProcess(browser, profile, headless = true, url = "about:blank")
        if (!process.launch()) return null
        return try {
            val session = process.openSession() ?: return null
            try {
                BrowserSignInResult(
                    cookies = session.cookies(),
                    email = if (wantsEmail) session.email() else null,
                )
            } finally {
                session.close()
            }
        } finally {
            process.close()
        }
    }
}

private class BrowserProcess(
    private val browser: InstalledBrowser,
    private val profile: File,
    private val headless: Boolean,
    private val url: String,
) : AutoCloseable {
    private val debugUrl = CompletableFuture<String>()
    private var process: Process? = null

    fun launch(): Boolean {
        killProfileProcesses(profile)
        profile.mkdirs()
        STALE_LOCKS.forEach { File(profile, it).delete() }
        BrowserCache.prepare(browser.family, profile)
        val args = when (browser.family) {
            BrowserFamily.CHROMIUM -> buildList {
                if (headless) {
                    add("--headless=new")
                    add("--remote-debugging-port=0")
                    add("--disable-gpu")
                }
                add("--user-data-dir=${profile.absolutePath}")
                add("--disk-cache-size=10485760")
                add("--no-first-run")
                add("--no-default-browser-check")
                if (!headless) add("--new-window")
                add(url)
            }

            BrowserFamily.FIREFOX -> buildList {
                if (headless) {
                    add("--headless")
                    add("--remote-debugging-port=0")
                }
                add("--no-remote")
                add("--new-instance")
                add("--profile")
                add(profile.absolutePath)
                add(url)
            }
        }
        val started = runCatching {
            ProcessBuilder(browser.command + args).redirectErrorStream(true).start()
        }.getOrNull() ?: return false
        process = started

        Thread({
            runCatching {
                started.inputStream.bufferedReader().forEachLine { line ->
                    if (debugUrl.isDone) return@forEachLine
                    val match = when (browser.family) {
                        BrowserFamily.CHROMIUM -> DEVTOOLS_REGEX.find(line)
                        BrowserFamily.FIREFOX -> BIDI_REGEX.find(line)
                    }
                    match?.let {
                        val value = it.groupValues[1]
                        debugUrl.complete(
                            if (browser.family == BrowserFamily.FIREFOX) "$value/session" else value
                        )
                    }
                }
            }
            if (!debugUrl.isDone) {
                debugUrl.completeExceptionally(IllegalStateException("browser closed"))
            }
        }, "spowlo-browser-output").apply { isDaemon = true }.start()
        return true
    }

    fun openSession(): DebugSession? {
        val url = runCatching {
            debugUrl.get(DEBUG_URL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }.getOrNull() ?: return null
        val session = when (browser.family) {
            BrowserFamily.CHROMIUM -> ChromiumDebugSession(url)
            BrowserFamily.FIREFOX -> FirefoxDebugSession(url)
        }
        if (session.open()) return session
        session.close()
        return null
    }

    fun isAlive(): Boolean = process?.isAlive == true

    override fun close() {
        runCatching {
            process?.let { started ->
                started.descendants().forEach { it.destroy() }
                started.destroy()
                if (!started.waitFor(3, TimeUnit.SECONDS)) {
                    started.descendants().forEach { it.destroyForcibly() }
                    started.destroyForcibly()
                }
            }
            killProfileProcesses(profile)
            BrowserCache.prune(browser.family, profile)
        }
    }

    companion object {
        private val DEVTOOLS_REGEX = Regex("DevTools listening on (ws://\\S+)")
        private val BIDI_REGEX = Regex("WebDriver BiDi listening on (ws://\\S+)")
        private val STALE_LOCKS = listOf(
            "lock",
            ".parentlock",
            "SingletonLock",
            "SingletonSocket",
            "SingletonCookie",
        )

        fun killProfileProcesses(profile: File) {
            val path = profile.absolutePath
            repeat(2) {
                ProcessHandle.allProcesses()
                    .filter { it.info().commandLine().orElse("").contains(path) }
                    .forEach { it.destroy() }
                Thread.sleep(150)
            }
        }
    }
}

private class ChromiumDebugSession(private val url: String) : DebugSession {
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val pending = ConcurrentHashMap<Int, CompletableFuture<JsonObject?>>()
    private val ids = AtomicInteger()
    private var socket: WebSocket? = null

    override fun open(): Boolean {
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
                    complete(text)
                }
            },
        )
        return runCatching { opened.get(10, TimeUnit.SECONDS) }.getOrDefault(false)
    }

    override fun cookies(): List<BrowserCookie> {
        val root = request("Storage.getCookies", buildJsonObject {}) ?: return emptyList()
        return root["cookies"]?.jsonArray?.mapNotNull { element ->
            val cookie = element.jsonObject
            val name = cookie["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val value = cookie["value"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val domain = cookie["domain"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val session = cookie["session"]?.jsonPrimitive?.booleanOrNull == true
            val expires = cookie["expires"]?.jsonPrimitive?.doubleOrNull?.toLong() ?: -1L
            BrowserCookie(
                domain = domain,
                name = name,
                value = value,
                path = cookie["path"]?.jsonPrimitive?.contentOrNull ?: "/",
                secure = cookie["secure"]?.jsonPrimitive?.booleanOrNull == true,
                httpOnly = cookie["httpOnly"]?.jsonPrimitive?.booleanOrNull == true,
                expires = if (session || expires < 0L) 0L else expires,
            )
        } ?: emptyList()
    }

    override fun email(): String? {
        val target = request("Target.createTarget", buildJsonObject { put("url", "about:blank") })
            ?.get("targetId")?.jsonPrimitive?.contentOrNull ?: return null
        val session = request(
            "Target.attachToTarget",
            buildJsonObject {
                put("targetId", target)
                put("flatten", true)
            },
        )?.get("sessionId")?.jsonPrimitive?.contentOrNull
        if (session == null) {
            request("Target.closeTarget", buildJsonObject { put("targetId", target) })
            return null
        }
        return try {
            request("Page.enable", null, session)
            request(
                "Page.navigate",
                buildJsonObject { put("url", ACCOUNT_URL) },
                session,
            )
            pollEmail { expression ->
                request(
                    "Runtime.evaluate",
                    buildJsonObject {
                        put("expression", expression)
                        put("returnByValue", true)
                    },
                    session,
                )?.get("result")?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull
            }
        } finally {
            request("Target.closeTarget", buildJsonObject { put("targetId", target) })
        }
    }

    override fun close() {
        runCatching { request("Browser.close", buildJsonObject {}) }
        socket?.close(1000, null)
        client.dispatcher.executorService.shutdown()
    }

    private fun request(
        method: String,
        params: JsonObject? = null,
        sessionId: String? = null,
    ): JsonObject? {
        val socket = socket ?: return null
        val id = ids.incrementAndGet()
        val future = CompletableFuture<JsonObject?>()
        pending[id] = future
        val payload = buildJsonObject {
            put("id", id)
            put("method", method)
            put("params", params ?: buildJsonObject {})
            if (sessionId != null) put("sessionId", sessionId)
        }
        socket.send(payload.toString())
        return try {
            future.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (error: Exception) {
            null
        } finally {
            pending.remove(id)
        }
    }

    private fun complete(text: String) {
        val message = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        val id = message["id"]?.jsonPrimitive?.intOrNull ?: return
        val future = pending.remove(id) ?: return
        if (message["error"] != null) {
            future.complete(null)
        } else {
            future.complete(message["result"]?.jsonObject)
        }
    }
}

private class FirefoxDebugSession(private val url: String) : DebugSession {
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val pending = ConcurrentHashMap<Int, CompletableFuture<JsonObject?>>()
    private val ids = AtomicInteger()
    private var socket: WebSocket? = null
    private var ready = false

    override fun open(): Boolean {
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
                    complete(text)
                }
            },
        )
        if (!runCatching { opened.get(10, TimeUnit.SECONDS) }.getOrDefault(false)) return false
        request(
            "session.new",
            buildJsonObject { put("capabilities", buildJsonObject {}) },
        )?.let { ready = true }
        return ready
    }

    override fun cookies(): List<BrowserCookie> {
        val root = request(
            "storage.getCookies",
            buildJsonObject { put("filter", buildJsonObject {}) },
        ) ?: return emptyList()
        return root["cookies"]?.jsonArray?.mapNotNull { element ->
            val cookie = element.jsonObject
            val name = cookie["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val value = cookie["value"].stringValue() ?: return@mapNotNull null
            val domain = cookie["domain"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            BrowserCookie(
                domain = domain,
                name = name,
                value = value,
                path = cookie["path"]?.jsonPrimitive?.contentOrNull ?: "/",
                secure = cookie["secure"]?.jsonPrimitive?.booleanOrNull == true,
                httpOnly = cookie["httpOnly"]?.jsonPrimitive?.booleanOrNull == true,
                expires = cookie["expiry"]?.jsonPrimitive?.doubleOrNull?.toLong() ?: 0L,
            )
        } ?: emptyList()
    }

    override fun email(): String? {
        val context = request(
            "browsingContext.create",
            buildJsonObject { put("type", "tab") },
        )?.get("context")?.jsonPrimitive?.contentOrNull ?: return null
        return try {
            runCatching {
                request(
                    "browsingContext.navigate",
                    buildJsonObject {
                        put("context", context)
                        put("url", ACCOUNT_URL)
                        put("wait", "complete")
                    },
                )
            }
            pollEmail { expression ->
                request(
                    "script.evaluate",
                    buildJsonObject {
                        put("expression", expression)
                        put(
                            "target",
                            buildJsonObject { put("context", context) },
                        )
                        put("awaitPromise", true)
                        put("resultOwnership", "none")
                    },
                )?.get("result")?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull
            }
        } finally {
            runCatching {
                request(
                    "browsingContext.close",
                    buildJsonObject { put("context", context) },
                )
            }
        }
    }

    override fun close() {
        if (ready) {
            runCatching { request("browser.close", buildJsonObject {}) }
        }
        socket?.close(1000, null)
        client.dispatcher.executorService.shutdown()
    }

    private fun request(method: String, params: JsonObject): JsonObject? {
        val socket = socket ?: return null
        val id = ids.incrementAndGet()
        val future = CompletableFuture<JsonObject?>()
        pending[id] = future
        val payload = buildJsonObject {
            put("id", id)
            put("method", method)
            put("params", params)
        }
        socket.send(payload.toString())
        return try {
            future.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (error: Exception) {
            null
        } finally {
            pending.remove(id)
        }
    }

    private fun complete(text: String) {
        val message = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        val id = message["id"]?.jsonPrimitive?.intOrNull ?: return
        val future = pending.remove(id) ?: return
        if (message["error"] != null) {
            future.complete(null)
        } else {
            future.complete(message["result"]?.jsonObject)
        }
    }
}

private fun JsonElement?.stringValue(): String? = when (this) {
    is JsonPrimitive -> contentOrNull
    is JsonObject -> this["value"]?.jsonPrimitive?.contentOrNull
    else -> null
}

private fun pollEmail(readText: (String) -> String?): String? {
    val deadline = System.currentTimeMillis() + ACCOUNT_TIMEOUT_MS
    while (System.currentTimeMillis() < deadline) {
        val text = readText("document.body ? document.body.innerText : ''").orEmpty()
        EMAIL_REGEX.find(text)?.let { return it.value }
        Thread.sleep(700)
    }
    return null
}

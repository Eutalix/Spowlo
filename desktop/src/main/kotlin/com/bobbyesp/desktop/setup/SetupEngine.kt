package com.bobbyesp.desktop.setup

import com.bobbyesp.desktop.DesktopConfig
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalTime

enum class Prereq(val title: String) {
    Java("Java 21"),
    Python("Python 3"),
    Ffmpeg("FFmpeg"),
}

data class PrereqInfo(val found: Boolean, val path: String? = null)

data class PrereqState(
    val java: PrereqInfo,
    val python: PrereqInfo,
    val ffmpeg: PrereqInfo,
) {
    val all: Boolean get() = java.found && python.found && ffmpeg.found

    fun found(prereq: Prereq): Boolean = when (prereq) {
        Prereq.Java -> java.found
        Prereq.Python -> python.found
        Prereq.Ffmpeg -> ffmpeg.found
    }

    fun info(prereq: Prereq): PrereqInfo = when (prereq) {
        Prereq.Java -> java
        Prereq.Python -> python
        Prereq.Ffmpeg -> ffmpeg
    }

    fun missing(): List<Prereq> = Prereq.entries.filter { !found(it) }
}

data class ExistingInstall(val dir: File, val version: String?, val commit: String?)

data class InstallOptions(
    val installDir: File,
    val downloadDir: File,
    val desktopShortcut: Boolean,
    val startMenuShortcut: Boolean,
)

class SetupCancelled : Exception("Setup cancelled")

fun defaultInstallDir(): File {
    val local = System.getenv("LOCALAPPDATA")
        ?: File(System.getProperty("user.home"), "AppData/Local").path
    return File(local, "Programs/Spowlo")
}

fun defaultDownloadDir(): File = DesktopConfig.defaultDownloadDir

fun detectPrereqs(): PrereqState {
    val programFiles = System.getenv("ProgramW6432") ?: System.getenv("ProgramFiles") ?: "C:\\Program Files"
    val programFilesX86 = System.getenv("ProgramFiles(x86)") ?: programFiles
    val localAppData = System.getenv("LOCALAPPDATA") ?: ""
    val javaHome = System.getenv("JAVA_HOME")

    val pathDirs = (System.getenv("PATH") ?: "")
        .split(';')
        .map { it.trim().trim('"') }
        .filter { it.isNotEmpty() }

    fun onPath(vararg names: String): File? = pathDirs.asSequence()
        .flatMap { dir -> names.asSequence().map { File(dir, it) } }
        .firstOrNull { it.isFile }

    fun inVersionDirs(parent: File, prefixes: List<String>, file: String): File? {
        val dirs = parent.listFiles { candidate ->
            candidate.isDirectory && prefixes.any { candidate.name.startsWith(it) }
        } ?: return null
        return dirs.sortedBy { it.name }.firstNotNullOfOrNull { dir -> File(dir, file).takeIf { it.isFile } }
    }

    val javaFile = onPath("javaw.exe", "java.exe")
        ?: javaHome?.let { File(it, "bin/javaw.exe").takeIf(File::isFile) ?: File(it, "bin/java.exe").takeIf(File::isFile) }
        ?: inVersionDirs(File(programFiles, "Eclipse Adoptium"), listOf("jre-", "jdk-"), "bin/javaw.exe")
        ?: inVersionDirs(File(programFiles, "Java"), listOf("jre", "jdk"), "bin/javaw.exe")
        ?: inVersionDirs(File(programFilesX86, "Eclipse Adoptium"), listOf("jre-", "jdk-"), "bin/javaw.exe")
        ?: inVersionDirs(File(programFilesX86, "Java"), listOf("jre", "jdk"), "bin/javaw.exe")
        ?: inVersionDirs(File(localAppData, "Programs/Eclipse Adoptium"), listOf("jre-", "jdk-"), "bin/javaw.exe")
        ?: inVersionDirs(File(programFiles, "Microsoft"), listOf("jdk"), "bin/javaw.exe")
        ?: inVersionDirs(File(programFiles, "Zulu"), listOf("zulu"), "bin/javaw.exe")
        ?: inVersionDirs(File(programFiles, "BellSoft"), listOf("jdk"), "bin/javaw.exe")
        ?: inVersionDirs(File(programFiles, "Amazon Corretto"), listOf("jdk"), "bin/javaw.exe")

    val pythonFile = onPath("python.exe")
        ?.takeUnless { it.absolutePath.contains("\\WindowsApps\\", ignoreCase = true) }
        ?: onPath("py.exe", "pyw.exe")
            ?.takeUnless { it.absolutePath.contains("\\WindowsApps\\", ignoreCase = true) }
            ?.let(::launcherPython)
        ?: inVersionDirs(
            File(localAppData, "Programs/Python"),
            listOf("Python310", "Python311", "Python312", "Python313", "Python314"),
            "python.exe",
        )
        ?: inVersionDirs(
            File(programFiles),
            listOf("Python310", "Python311", "Python312", "Python313", "Python314"),
            "python.exe",
        )

    val ffmpegFile = onPath("ffmpeg.exe")
        ?: wingetFfmpeg(File(localAppData, "Microsoft/WinGet/Packages"))
        ?: inVersionDirs(File(programFiles), listOf("ffmpeg"), "bin/ffmpeg.exe")

    return PrereqState(
        java = PrereqInfo(javaFile != null, javaFile?.absolutePath),
        python = PrereqInfo(pythonFile != null, pythonFile?.absolutePath),
        ffmpeg = PrereqInfo(ffmpegFile != null, ffmpegFile?.absolutePath),
    )
}

private fun launcherPython(launcher: File): File? = runCatching {
    val process = ProcessBuilder(
        launcher.absolutePath,
        "-3",
        "-c",
        "import sys; print(sys.executable); sys.exit(0 if sys.version_info >= (3, 10) else 1)",
    ).redirectErrorStream(true).start()
    val text = process.inputStream.bufferedReader().use { it.readText().take(2_000) }
    if (!process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) || process.exitValue() != 0) {
        return@runCatching null
    }
    text.lineSequence()
        .map(String::trim)
        .lastOrNull { it.endsWith("python.exe", ignoreCase = true) }
        ?.let(::File)
        ?.takeIf(File::isFile)
}.getOrNull()

internal fun wingetFfmpeg(packages: File): File? {
    val roots = packages.listFiles { candidate ->
        candidate.isDirectory && candidate.name.startsWith("Gyan.FFmpeg")
    } ?: return null
    return roots.asSequence()
        .flatMap { root -> root.listFiles { candidate -> candidate.isDirectory }?.asSequence() ?: emptySequence() }
        .map { File(it, "bin/ffmpeg.exe") }
        .firstOrNull { it.isFile }
}

fun prerequisiteCommand(prereq: Prereq): String = when (prereq) {
    Prereq.Java ->
        "winget install -e --id EclipseAdoptium.Temurin.21.JRE --accept-source-agreements --accept-package-agreements"

    Prereq.Python ->
        "winget install -e --id Python.Python.3.12 --accept-source-agreements --accept-package-agreements"

    Prereq.Ffmpeg ->
        "winget install -e --id Gyan.FFmpeg.Essentials --accept-source-agreements --accept-package-agreements"
}

fun openPrerequisiteInstaller(prereqs: List<Prereq>): Process {    require(prereqs.isNotEmpty()) { "No prerequisites selected" }
    val names = prereqs.joinToString(", ") { it.title }
    val commands = prereqs.joinToString("\n") { prerequisiteCommand(it) }
    val script = """
        @echo off
        title Spowlo setup
        echo Installing $names with winget.
        echo.
        where winget >nul 2>&1 || (echo winget was not found. Install "App Installer" from the Microsoft Store. & pause & exit /b 1)
        $commands
        echo.
        echo Finished. Setup checks again automatically.
        pause
    """.trimIndent().replace("\n", "\r\n")
    val bat = File.createTempFile("spowlo-tools-", ".bat").apply {
        writeText(script)
        deleteOnExit()
    }
    return ProcessBuilder("cmd.exe", "/d", "/c", bat.absolutePath)
        .redirectErrorStream(true)
        .start()
}

object SetupLog {
    val file: File get() = File(DesktopConfig.dataDir, "setup.log")

    fun reset() {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText("")
        }
    }

    fun line(text: String) {
        runCatching {
            file.parentFile?.mkdirs()
            file.appendText("${LocalTime.now().withNano(0)}  $text\n")
        }
    }

    fun tail(limit: Int = 6_000): String = runCatching { file.readText().takeLast(limit) }.getOrDefault("")
}

fun install(
    payload: File,
    options: InstallOptions,
    stateFile: File?,
    optionsFile: File?,
    onProgress: (Float, String) -> Unit,
    cancelled: () -> Boolean,
) {
    require(payload.isDirectory) { "Missing setup payload: ${payload.path}" }
    val target = options.installDir.absoluteFile
    val parent = target.parentFile ?: error("Invalid install folder: ${target.path}")
    if (!parent.isDirectory && !parent.mkdirs()) error("Cannot create ${parent.path}")

    SetupLog.reset()
    SetupLog.line("Spowlo setup for ${options.installDir.path}")
    SetupLog.line("Download folder: ${options.downloadDir.path}")
    SetupLog.line("Shortcuts: desktop=${options.desktopShortcut} startmenu=${options.startMenuShortcut}")

    val stamp = "${ProcessHandle.current().pid()}-${System.nanoTime()}"
    val staging = File(parent, "${target.name}.staging-$stamp")
    val backup = File(parent, "${target.name}.old-$stamp")

    var replaced = false
    try {
        onProgress(0f, "Closing Spowlo")
        val closed = closeRunningApp()
        if (closed > 0) SetupLog.line("closed Spowlo ($closed)")

        staging.deleteRecursively()
        if (!staging.mkdirs()) error("Cannot create ${staging.path}")

        val files = payload.walkTopDown().filter { it.isFile }.toList()
        val total = files.sumOf { it.length().coerceAtLeast(1) }
        var copied = 0L

        for (source in files) {
            if (cancelled()) throw SetupCancelled()
            val relative = source.relativeTo(payload).path
            val destination = File(staging, relative)
            destination.parentFile?.mkdirs()
            try {
                source.inputStream().use { input ->
                    destination.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (cancelled()) throw SetupCancelled()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            onProgress(0.9f * copied / total, relative)
                        }
                    }
                }
            } catch (error: IOException) {
                throw IOException("Couldn't copy $relative: ${error.message}", error)
            }
            SetupLog.line("copied $relative")
        }

        if (cancelled()) throw SetupCancelled()
        onProgress(0.93f, "Replacing the installed files")

        if (target.exists()) {
            try {
                Files.move(target.toPath(), backup.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (error: IOException) {
                throw IOException(
                    "Couldn't replace the existing install. Close Spowlo and try again. (${error.message})",
                    error,
                )
            }
        }
        try {
            Files.move(staging.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (error: IOException) {
            if (backup.exists()) Files.move(backup.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            throw IOException("Couldn't move the new files into place.", error)
        }
        replaced = true

        stateFile?.let {
            it.parentFile?.mkdirs()
            it.writeBytes("\uFEFF${target.absolutePath}".toByteArray(Charsets.UTF_16LE))
        }
        optionsFile?.let {
            it.parentFile?.mkdirs()
            val text = "desktop=${if (options.desktopShortcut) 1 else 0}\r\n" +
                "startmenu=${if (options.startMenuShortcut) 1 else 0}\r\n"
            it.writeBytes("\uFEFF$text".toByteArray(Charsets.UTF_16LE))
        }
        runCatching { writeDownloadDir(options.downloadDir) }
            .onFailure { SetupLog.line("settings write failed: ${it.message}") }

        backup.deleteRecursively()
        replaced = false
        onProgress(1f, "Finished")
        SetupLog.line("installed ${options.installDir.path}")
    } catch (error: Throwable) {
        if (replaced) {
            runCatching {
                target.deleteRecursively()
                if (backup.exists()) Files.move(backup.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            }
        }
        staging.deleteRecursively()
        SetupLog.line("failed: ${error.message}")
        throw error
    }
}

fun existingDownloadDir(): File? {
    val file = DesktopConfig.settingsFile
    if (!file.isFile) return null
    return runCatching {
        Json.parseToJsonElement(file.readText()).jsonObject["downloadDir"]
            ?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
    }.getOrNull()
}

fun writeDownloadDir(dir: File) {
    val file = DesktopConfig.settingsFile
    val existing = if (file.isFile) {
        runCatching { Json.parseToJsonElement(file.readText()).jsonObject }.getOrNull()
    } else {
        null
    }
    if (existing?.get("downloadDir")?.jsonPrimitive?.contentOrNull == dir.absolutePath) return

    val merged = buildJsonObject {
        existing?.forEach { (key, value) -> put(key, value) }
        put("downloadDir", JsonPrimitive(dir.absolutePath))
    }
    file.parentFile?.mkdirs()
    file.writeText(merged.toString())
}

fun launchApp(target: File) {    val javaw = File(System.getProperty("java.home"), "bin/javaw.exe").takeIf { it.isFile }
        ?: File(target, "jre/bin/javaw.exe").takeIf { it.isFile }
        ?: return
    ProcessBuilder(
        javaw.absolutePath,
        "-Dspowlo.home=${target.absolutePath}",
        "-cp",
        File(target, "lib/*").path,
        "com.bobbyesp.desktop.MainKt",
    ).directory(target).start()
}

private const val APP_MAIN_CLASS = "com.bobbyesp.desktop.MainKt"

fun runningAppPids(): List<Long> {
    val pids = linkedSetOf<Long>()
    runCatching {
        val file = File(DesktopConfig.runtimeDir, "instance.pid")
        file.readText().trim().toLongOrNull()?.let { pid ->
            ProcessHandle.of(pid).ifPresent { handle ->
                val command = handle.info().commandLine().orElse("")
                if (handle.isAlive && (command.isEmpty() || command.contains(APP_MAIN_CLASS, true))) {
                    pids += pid
                }
            }
        }
    }
    runCatching {
        ProcessHandle.allProcesses().forEach { handle ->
            if (!handle.isAlive || handle.pid() == ProcessHandle.current().pid()) return@forEach
            val command = handle.info().commandLine().orElse(null) ?: return@forEach
            if (command.contains(APP_MAIN_CLASS, ignoreCase = true)) pids += handle.pid()
        }
    }
    return pids.toList()
}

fun closeRunningApp(): Int {
    val handles = runningAppPids()
        .mapNotNull { pid -> ProcessHandle.of(pid).orElse(null) }
        .filter { it.isAlive }
    if (handles.isEmpty()) return 0

    SetupLog.line("closing Spowlo: ${handles.joinToString { it.pid().toString() }}")
    handles.forEach { handle ->
        runCatching {
            handle.descendants().use { stream ->
                stream.forEach { child -> runCatching { child.destroy() } }
            }
        }
        runCatching { handle.destroy() }
    }

    val deadline = System.currentTimeMillis() + 4_000
    while (System.currentTimeMillis() < deadline && handles.any { it.isAlive }) {
        Thread.sleep(100)
    }
    handles.filter { it.isAlive }.forEach { runCatching { it.destroyForcibly() } }
    Thread.sleep(300)

    if (handles.any { it.isAlive }) {
        throw IOException("Spowlo is still running. Close it and try again.")
    }
    return handles.size
}

fun detectExistingInstall(): ExistingInstall? {
    val dir = registryString("Software\\Spowlo", "InstallDir")?.let(::File) ?: defaultInstallDir()
    val installed = File(dir, "lib/desktop.jar").isFile || File(dir, "uninstall.exe").isFile
    if (!installed) return null
    return ExistingInstall(
        dir = dir,
        version = registryString("Software\\Spowlo", "Version"),
        commit = registryString("Software\\Spowlo", "Commit"),
    )
}

fun startMenuShortcutExists(): Boolean {
    val appData = System.getenv("APPDATA") ?: return false
    return File(appData, "Microsoft/Windows/Start Menu/Programs/Spowlo/Spowlo.lnk").isFile
}

fun desktopShortcutExists(): Boolean {
    val home = System.getProperty("user.home") ?: return false
    return File(home, "Desktop/Spowlo.lnk").isFile || File(home, "OneDrive/Desktop/Spowlo.lnk").isFile
}

fun installSize(dir: File): Long = runCatching {
    dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}.getOrDefault(0L)

private interface Advapi32 : Library {
    fun RegGetValueW(
        hKey: Pointer,
        subKey: WString,
        value: WString?,
        flags: Int,
        type: IntByReference?,
        data: Pointer?,
        size: IntByReference,
    ): Int
}

private val advapi32: Advapi32 by lazy { Native.load("advapi32", Advapi32::class.java) }

private val HKEY_CURRENT_USER = Pointer(-2147483647L)
private const val RRF_RT_REG_SZ = 0x00000002
private const val RRF_SUBKEY_WOW6432KEY = 0x00020000

private fun registryString(path: String, name: String): String? {
    // NSIS runs as a 32-bit process, so its keys can land in either registry view.
    for (view in intArrayOf(0, RRF_SUBKEY_WOW6432KEY)) {
        val value = runCatching {
            val buffer = com.sun.jna.Memory(2048L)
            val size = IntByReference(2048)
            val result = advapi32.RegGetValueW(
                HKEY_CURRENT_USER,
                WString(path),
                WString(name),
                RRF_RT_REG_SZ or view,
                null,
                buffer,
                size,
            )
            if (result != 0 || size.value < 2) return@runCatching null
            String(buffer.getCharArray(0, size.value / 2)).trimEnd('\u0000').takeIf { it.isNotBlank() }
        }.getOrNull()
        if (value != null) return value
    }
    return null
}

package com.bobbyesp.desktop

import com.bobbyesp.desktop.setup.wingetFfmpeg
import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import com.bobbyesp.library.RunnerScripts
import com.bobbyesp.library.SpotDLRequest
import com.bobbyesp.library.SpotDLResponse
import com.bobbyesp.library.data.local.streams.StreamGobbler
import com.bobbyesp.library.data.local.streams.StreamProcessExtractor
import com.bobbyesp.library.util.exceptions.CanceledException
import com.bobbyesp.library.util.exceptions.SpotDLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

class SpotDLRuntime {

    data class Status(
        val ready: Boolean,
        val python: String?,
        val ffmpeg: String?,
        val detail: String,
    )

    private val processes: MutableMap<String, Process> = Collections.synchronizedMap(ConcurrentHashMap())
    private val isWindows = DesktopConfig.isWindows
    private val trimMarker = File(DesktopConfig.runtimeDir, "trim.version")
    private val trimLock = ReentrantLock()
    private val trimDone = trimLock.newCondition()

    @Volatile
    private var trimming = false

    fun needsTrim(): Boolean =
        trimMarker.takeIf { it.isFile }?.readText()?.trim() != TRIM_VERSION

    fun trimIfNeeded(onLine: (String) -> Unit) {
        if (!needsTrim()) return
        val python = DesktopConfig.venvPython.takeIf { it.canExecute() } ?: return

        trimLock.lock()
        try {
            if (!needsTrim()) return
            trimming = true
        } finally {
            trimLock.unlock()
        }

        try {
            PythonRuntimeTrimmer.writeConstraints(DesktopConfig.constraintsFile)
            if (PythonRuntimeTrimmer.trim(python, DesktopConfig.constraintsFile, onLine)) {
                trimMarker.writeText(TRIM_VERSION)
            }
        } finally {
            trimLock.lock()
            trimming = false
            trimDone.signalAll()
            trimLock.unlock()
        }
    }

    fun status(): Status {
        val python = DesktopConfig.venvPython.takeIf { it.canExecute() && venvHealthy() }
        val ffmpeg = findFfmpeg()
        val runner = DesktopConfig.runnerFile.takeIf { it.isFile }
        val ready = python != null && ffmpeg != null && runner != null
        val detail = when {
            python == null -> desktopString(Res.string.runtime_status_no_python)
            ffmpeg == null -> desktopString(Res.string.runtime_status_no_ffmpeg)
            runner == null -> desktopString(Res.string.runtime_status_no_runner)
            else -> desktopString(Res.string.runtime_status_ready)
        }
        return Status(ready, python?.absolutePath, ffmpeg?.absolutePath, detail)
    }

    fun systemPythonFile(): File? = findSystemPython()

    fun systemFfmpegFile(): File? = findFfmpeg()

    fun jsRuntimeArgument(): String? {
        val bundled = bundledJsRuntime()
        if (bundled != null) {
            return "--js-runtimes quickjs:\"${bundled.absolutePath}\""
        }
        val name = listOf("deno", "node", "bun")
            .firstOrNull { findOnPath(if (isWindows) "$it.exe" else it) != null }
            ?: return null
        return "--js-runtimes $name"
    }

    private fun bundledJsRuntime(): File? {
        val name = if (isWindows) "qjs.exe" else "qjs"
        val target = File(DesktopConfig.runtimeDir, name)
        val bytes = javaClass.getResourceAsStream("/qjs/$name")?.use { it.readBytes() }
            ?: DesktopConfig.appDir?.let { File(it, "qjs/$name").takeIf(File::isFile) }?.readBytes()
            ?: return target.takeIf { it.canExecute() }
        return runCatching {
            if (!target.isFile || target.length() != bytes.size.toLong()) {
                target.parentFile?.mkdirs()
                val temp = File(target.parentFile, "$name.tmp")
                temp.writeBytes(bytes)
                temp.setExecutable(true)
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            target.setExecutable(true)
            target.takeIf { it.isFile }
        }.getOrNull()
    }

    suspend fun setup(onLine: (String) -> Unit): Status = withContext(Dispatchers.IO) {
        DesktopConfig.ensure()
        val systemPython = findSystemPython()
            ?: throw IllegalStateException(desktopString(Res.string.runtime_no_python_interpreter))
        onLine("Using ${systemPython.absolutePath}")

        if (!DesktopConfig.venvPython.canExecute() || !venvHealthy()) {
            onLine("Creating virtual environment...")
            runCatching { DesktopConfig.venvDir.deleteRecursively() }
            runCommand(listOf(systemPython.absolutePath, "-m", "venv", DesktopConfig.venvDir.absolutePath), onLine)
        }

        val python = DesktopConfig.venvPython.absolutePath
        trimMarker.delete()
        PythonRuntimeTrimmer.writeConstraints(DesktopConfig.constraintsFile)
        onLine("Updating pip...")
        runCatching {
            runCommand(listOf(python, "-m", "pip", "install", "--upgrade", "--no-cache-dir", "pip"), onLine)
        }.onFailure { onLine("pip upgrade failed: ${it.message}") }

        onLine("Installing spotdl and dependencies...")
        runCommand(
            listOf(
                python, "-m", "pip", "install", "--upgrade", "--no-cache-dir",
                "-c", DesktopConfig.constraintsFile.absolutePath,
                "spotdl",
            ),
            onLine,
        )

        onLine("Trimming unused runtime packages...")
        if (PythonRuntimeTrimmer.trim(DesktopConfig.venvPython, DesktopConfig.constraintsFile, onLine)) {
            trimMarker.writeText(TRIM_VERSION)
        }

        DesktopConfig.runnerFile.writeText(RunnerScripts.DOWNLOAD_RUNNER_SCRIPT)
        onLine("Runtime ready.")
        status()
    }

    @Throws(SpotDLException::class, InterruptedException::class, CanceledException::class)
    fun execute(
        request: SpotDLRequest,
        processId: String? = null,
        callback: ((Float, Long, String) -> Unit)? = null,
    ): SpotDLResponse {
        val state = status()
        if (!state.ready) throw SpotDLException(state.detail)
        if (processId != null && processes.containsKey(processId)) {
            throw SpotDLException("Process ID already exists")
        }

        request.addOption("--ffmpeg", state.ffmpeg!!)
        if (!request.hasOption("--cache-path") ||
            request.getOption("--cache-dir") == null ||
            request.hasOption("--use-cache-file")
        ) {
            request.addOption("--no-cache")
        }

        val args = request.buildCommand()
        val command = mutableListOf<String>()
        command += DesktopConfig.venvPython.absolutePath
        if (args.firstOrNull() == "download" && DesktopConfig.runnerFile.isFile) {
            command += DesktopConfig.runnerFile.absolutePath
        } else {
            command += "-m"
            command += "spotdl"
        }
        command += args

        trimLock.lock()
        try {
            while (trimming) trimDone.await()
        } finally {
            trimLock.unlock()
        }

        val process = try {
            ProcessBuilder(command).apply {
                environment().apply {
                    put("PATH", searchPath(state.ffmpeg))
                    put("HOME", DesktopConfig.spotdlHome.absolutePath)
                    if (isWindows) {
                        put("USERPROFILE", DesktopConfig.spotdlHome.absolutePath)
                        put("TEMP", DesktopConfig.tmpDir.absolutePath)
                        put("TMP", DesktopConfig.tmpDir.absolutePath)
                    } else {
                        put("TMPDIR", DesktopConfig.tmpDir.absolutePath)
                    }
                    put("PYTHONUNBUFFERED", "1")
                    put("PYTHONUTF8", "1")
                    put("PYTHONIOENCODING", "utf-8")
                    put("TERM", "xterm-256color")
                    put("FORCE_COLOR", "true")
                }
            }.start()
        } catch (e: IOException) {
            throw SpotDLException(e)
        }

        if (processId != null) processes[processId] = process
        val outBuffer = StringBuilder()
        val errBuffer = StringBuilder()
        val startedAt = System.currentTimeMillis()

        val stdOutProcessor = StreamProcessExtractor(outBuffer, process.inputStream, callback)
        val stdErrProcessor = StreamGobbler(errBuffer, process.errorStream)

        val exitCode = try {
            stdOutProcessor.join()
            stdErrProcessor.join()
            process.waitFor()
        } catch (e: InterruptedException) {
            process.destroy()
            if (processId != null) processes.remove(processId)
            throw e
        }

        val out = outBuffer.toString()
        val err = errBuffer.toString()
        val canceled = processId != null && !processes.containsKey(processId)
        if (canceled) throw CanceledException()
        if (processId != null) processes.remove(processId)

        if (exitCode > 0 && !ignoreErrors(request, out)) {
            throw SpotDLException(errorDetails(err, out))
        }

        return SpotDLResponse(command, exitCode, System.currentTimeMillis() - startedAt, out, err)
    }

    private fun ignoreErrors(request: SpotDLRequest, out: String): Boolean {
        if (request.hasOption("download")) return false
        return out.isNotEmpty() && !request.hasOption("--print-errors")
    }

    fun cancel(processId: String): Boolean {
        val process = processes.remove(processId) ?: return false
        process.descendants().forEach { it.destroy() }
        process.destroy()
        return true
    }

    fun isRunning(processId: String): Boolean = processes.containsKey(processId)

    private fun runCommand(command: List<String>, onLine: (String) -> Unit) {
        val process = ProcessBuilder(command)
            .apply {
                environment().apply {
                    put("PYTHONUTF8", "1")
                    put("PYTHONIOENCODING", "utf-8")
                }
            }
            .redirectErrorStream(true)
            .start()
        process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { onLine(it) }
        }
        val code = process.waitFor()
        if (code != 0) throw IllegalStateException("${command.first()} exited with code $code")
    }

    private fun searchPath(ffmpeg: String): String {
        val ffmpegDir = File(ffmpeg).parent.orEmpty()
        return listOf(
            DesktopConfig.venvBin.absolutePath,
            ffmpegDir,
            System.getenv("PATH").orEmpty(),
        )
            .filter { it.isNotBlank() }
            .joinToString(File.pathSeparator)
    }

    private fun findOnPath(name: String): File? {
        System.getenv("PATH").orEmpty()
            .split(File.pathSeparator)
            .filter { it.isNotBlank() }
            .forEach { dir ->
                val candidate = File(dir, name)
                if (candidate.canExecute()) return candidate
            }
        return null
    }

    private fun venvHealthy(): Boolean {
        if (!DesktopConfig.venvPython.canExecute()) return false
        val config = File(DesktopConfig.venvDir, "pyvenv.cfg").takeIf { it.isFile } ?: return false
        val home = config.readLines()
            .firstOrNull { it.substringBefore('=').trim().equals("home", ignoreCase = true) }
            ?.substringAfter('=')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return false
        return File(home).isDirectory
    }

    private fun findFfmpeg(): File? {
        val configured = SettingsStore.value.ffmpegPath.trim()
        if (configured.isNotEmpty()) {
            return File(configured).takeIf { it.canExecute() }
        }
        val name = if (isWindows) "ffmpeg.exe" else "ffmpeg"
        System.getenv("PATH").orEmpty()
            .split(File.pathSeparator)
            .filter { it.isNotBlank() }
            .forEach { dir ->
                val candidate = File(dir, name)
                if (candidate.canExecute()) return candidate
            }
        if (isWindows) {
            System.getenv("LOCALAPPDATA")?.let { local ->
                wingetFfmpeg(File(local, "Microsoft/WinGet/Packages"))?.let { return it }
            }
            return null
        }
        return listOf("/usr/bin/ffmpeg", "/usr/local/bin/ffmpeg")
            .map(::File)
            .firstOrNull { it.canExecute() }
    }

    private fun findSystemPython(): File? {
        val configured = SettingsStore.value.pythonPath.trim()
        if (configured.isNotEmpty()) {
            return File(configured).takeIf { it.canExecute() }
        }
        if (isWindows) {
            windowsLauncherPython()?.let { return it }
            windowsInstalledPython()?.let { return it }
        }
        val candidates = listOf("python3.13", "python3.12", "python3.11", "python3.10", "python3", "python")
            .map { if (isWindows) "$it.exe" else it }
        val dirs = System.getenv("PATH").orEmpty()
            .split(File.pathSeparator)
            .filter { it.isNotBlank() }
        for (name in candidates) {
            for (dir in dirs) {
                val candidate = File(dir, name)
                if (candidate.canExecute()) return candidate
            }
        }
        return null
    }

    private fun windowsLauncherPython(): File? {
        return runCatching {
            val process = ProcessBuilder(
                "py",
                "-3",
                "-c",
                "import sys; print(sys.executable); sys.exit(0 if sys.version_info >= (3, 10) else 1)",
            )
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
            if (!process.waitFor(15, TimeUnit.SECONDS) || process.exitValue() != 0) return@runCatching null
            output.lineSequence()
                .map(String::trim)
                .lastOrNull { it.isNotEmpty() }
                ?.let(::File)
                ?.takeIf { it.isFile }
        }.getOrNull()
    }

    private fun windowsInstalledPython(): File? {
        val roots = listOfNotNull(
            System.getenv("LOCALAPPDATA")?.let { File(it, "Programs/Python") },
            System.getenv("ProgramFiles")?.let(::File),
        )
        return roots.asSequence()
            .flatMap { root ->
                listOf("Python313", "Python312", "Python311", "Python310")
                    .asSequence()
                    .map { File(root, "$it/python.exe") }
            }
            .firstOrNull { it.canExecute() }
    }

    private fun errorDetails(err: String, out: String): String =
        listOf(
            err.trim().takeLast(MAX_ERROR_DETAILS_LENGTH),
            out.trim().takeLast(MAX_ERROR_DETAILS_LENGTH / 2),
        ).filter { it.isNotEmpty() }.joinToString("\n")

    private companion object {
        private const val MAX_ERROR_DETAILS_LENGTH = 8_000
        private const val TRIM_VERSION = "2"
    }
}

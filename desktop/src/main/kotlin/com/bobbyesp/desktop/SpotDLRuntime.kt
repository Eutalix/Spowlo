package com.bobbyesp.desktop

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
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

class SpotDLRuntime {

    data class Status(
        val ready: Boolean,
        val python: String?,
        val ffmpeg: String?,
        val detail: String,
    )

    private val processes: MutableMap<String, Process> = Collections.synchronizedMap(ConcurrentHashMap())

    fun status(): Status {
        val python = DesktopConfig.venvPython.takeIf { it.canExecute() }
        val ffmpeg = findFfmpeg()
        val runner = DesktopConfig.runnerFile.takeIf { it.isFile }
        val ready = python != null && ffmpeg != null && runner != null
        val detail = when {
            python == null -> "Python environment is not set up"
            ffmpeg == null -> "ffmpeg was not found on PATH"
            runner == null -> "Download runner is missing"
            else -> "Ready"
        }
        return Status(ready, python?.absolutePath, ffmpeg?.absolutePath, detail)
    }

    suspend fun setup(onLine: (String) -> Unit): Status = withContext(Dispatchers.IO) {
        DesktopConfig.ensure()
        val systemPython = findSystemPython()
            ?: throw IllegalStateException(
                "No Python 3.10+ interpreter found. Install one or set the path in settings."
            )
        onLine("Using ${systemPython.absolutePath}")

        if (!DesktopConfig.venvPython.canExecute()) {
            onLine("Creating virtual environment...")
            runCommand(listOf(systemPython.absolutePath, "-m", "venv", DesktopConfig.venvDir.absolutePath), onLine)
        }

        val python = DesktopConfig.venvPython.absolutePath
        onLine("Updating pip...")
        runCatching { runCommand(listOf(python, "-m", "pip", "install", "--upgrade", "pip"), onLine) }
            .onFailure { onLine("pip upgrade failed: ${it.message}") }

        onLine("Installing spotdl and dependencies...")
        runCommand(listOf(python, "-m", "pip", "install", "--upgrade", "spotdl"), onLine)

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

        val process = try {
            ProcessBuilder(command).apply {
                environment().apply {
                    put("PATH", searchPath(state.ffmpeg))
                    put("HOME", DesktopConfig.spotdlHome.absolutePath)
                    put("TMPDIR", DesktopConfig.tmpDir.absolutePath)
                    put("PYTHONUNBUFFERED", "1")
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
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        process.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { onLine(it) }
        }
        val code = process.waitFor()
        if (code != 0) throw IllegalStateException("${command.first()} exited with code $code")
    }

    private fun searchPath(ffmpeg: String): String {
        val venvBin = File(DesktopConfig.venvDir, "bin").absolutePath
        val ffmpegDir = File(ffmpeg).parent.orEmpty()
        return listOf(venvBin, ffmpegDir, System.getenv("PATH").orEmpty())
            .filter { it.isNotBlank() }
            .joinToString(":")
    }

    private fun findFfmpeg(): File? {
        val configured = SettingsStore.value.ffmpegPath.trim()
        if (configured.isNotEmpty()) {
            return File(configured).takeIf { it.canExecute() }
        }
        val names = listOf("ffmpeg")
        System.getenv("PATH").orEmpty().split(':').filter { it.isNotBlank() }.forEach { dir ->
            names.forEach { name ->
                val candidate = File(dir, name)
                if (candidate.canExecute()) return candidate
            }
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
        val candidates = listOf("python3.13", "python3.12", "python3.11", "python3.10", "python3")
        val dirs = System.getenv("PATH").orEmpty().split(':').filter { it.isNotBlank() }
        for (name in candidates) {
            for (dir in dirs) {
                val candidate = File(dir, name)
                if (candidate.canExecute()) return candidate
            }
        }
        return null
    }

    private fun errorDetails(err: String, out: String): String =
        listOf(
            err.trim().takeLast(MAX_ERROR_DETAILS_LENGTH),
            out.trim().takeLast(MAX_ERROR_DETAILS_LENGTH / 2),
        ).filter { it.isNotEmpty() }.joinToString("\n")

    private companion object {
        private const val MAX_ERROR_DETAILS_LENGTH = 8_000
    }
}

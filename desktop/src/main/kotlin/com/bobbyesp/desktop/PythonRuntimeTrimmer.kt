package com.bobbyesp.desktop

import com.bobbyesp.library.RunnerScripts
import java.io.File

object PythonRuntimeTrimmer {

    private const val SOUNDCLOUD_VERSION = "1.6.2"

    private val removablePackages = listOf(
        "fastapi",
        "uvicorn",
        "starlette",
        "pydantic",
        "pydantic-core",
        "anyio",
        "sniffio",
        "jinja2",
        "markupsafe",
        "websockets",
        "datastar-py",
        "python-multipart",
        "h11",
        "click",
        "annotated-types",
        "annotated-doc",
        "typing-inspection",
        "markdown-it-py",
        "mdurl",
        "spotipyfree",
        "spotapi",
        "pymongo",
        "pillow",
        "pycryptodomex",
        "dnspython",
        "pyotp",
        "validators",
        "readerwriterlock",
        "pykakasi",
        "jaconv",
        "curl-cffi",
        "cffi",
        "pycparser",
    )

    private val leftoverDirectories = listOf(
        "fastapi",
        "uvicorn",
        "starlette",
        "pydantic",
        "pydantic_core",
        "anyio",
        "sniffio",
        "jinja2",
        "markupsafe",
        "websockets",
        "datastar_py",
        "python_multipart",
        "multipart",
        "h11",
        "click",
        "annotated_types",
        "annotated_doc",
        "typing_inspection",
        "markdown_it",
        "mdurl",
        "spotipyfree",
        "SpotipyFree",
        "spotapi",
        "pymongo",
        "bson",
        "gridfs",
        "PIL",
        "pillow.libs",
        "Cryptodome",
        "dns",
        "pyotp",
        "validators",
        "readerwriterlock",
        "pykakasi",
        "jaconv",
    )

    private val keepLexers = setOf("__init__.py", "_mapping.py", "python.py", "special.py")

    fun writeConstraints(file: File) {
        file.parentFile?.mkdirs()
        file.writeText("soundcloud-v2==$SOUNDCLOUD_VERSION\n")
    }

    fun trim(python: File, constraints: File, onLine: (String) -> Unit): Boolean {
        val sitePackages = findSitePackages(python)
        if (sitePackages == null) {
            onLine("Could not locate site-packages, skipping runtime trim")
            return false
        }

        if (constraints.isFile) {
            onLine("Pinning soundcloud-v2...")
            run(
                python,
                listOf(
                    "-m", "pip", "install", "--no-cache-dir", "--no-deps",
                    "-c", constraints.absolutePath,
                    "soundcloud-v2==$SOUNDCLOUD_VERSION",
                ),
                onLine,
                ignoreFailure = true,
            )
        }

        onLine("Removing unused Python packages...")
        run(python, listOf("-m", "pip", "uninstall", "-y") + removablePackages, onLine)
        leftoverDirectories.forEach { File(sitePackages, it).deleteRecursively() }

        writeShim(sitePackages, "SpotipyFree", RunnerScripts.SPOTIPYFREE_SHIM)
        writeShim(sitePackages, "pykakasi", RunnerScripts.PYKAKASI_SHIM)
        trimPygments(sitePackages)

        run(python, listOf("-m", "pip", "cache", "purge"), onLine, ignoreFailure = true)
        return true
    }

    private fun findSitePackages(python: File): File? {
        val process = ProcessBuilder(
            python.absolutePath,
            "-c",
            "import sysconfig; print(sysconfig.get_paths()['purelib'])",
        )
            .apply { pythonEnvironment() }
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
        if (process.waitFor() != 0) return null
        return output.lineSequence().lastOrNull()?.let(::File)?.takeIf { it.isDirectory }
    }

    private fun trimPygments(sitePackages: File) {
        val lexers = File(sitePackages, "pygments/lexers")
        if (!lexers.isDirectory) return
        lexers.listFiles()?.forEach { entry ->
            if (entry.name !in keepLexers) entry.deleteRecursively()
        }
    }

    private fun writeShim(sitePackages: File, name: String, content: String) {
        val directory = File(sitePackages, name)
        directory.mkdirs()
        File(directory, "__init__.py").writeText(content.trimIndent() + "\n")
    }

    private fun run(
        python: File,
        arguments: List<String>,
        onLine: (String) -> Unit,
        ignoreFailure: Boolean = false,
    ) {
        val process = ProcessBuilder(listOf(python.absolutePath) + arguments)
            .apply { pythonEnvironment() }
            .redirectErrorStream(true)
            .start()
        process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach(onLine)
        }
        val code = process.waitFor()
        if (code != 0 && !ignoreFailure) {
            onLine("Command failed ($code): ${arguments.joinToString(" ")}")
        }
    }

    private fun ProcessBuilder.pythonEnvironment(): ProcessBuilder = apply {
        environment().apply {
            put("PYTHONUTF8", "1")
            put("PYTHONIOENCODING", "utf-8")
        }
    }
}

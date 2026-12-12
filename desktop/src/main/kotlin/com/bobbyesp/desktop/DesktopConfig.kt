package com.bobbyesp.desktop

import java.io.File

object DesktopConfig {
    private val home = System.getProperty("user.home")

    private fun xdg(name: String, fallback: String): File =
        File(System.getenv(name) ?: File(home, fallback).absolutePath)

    val dataDir = File(xdg("XDG_DATA_HOME", ".local/share"), "spowlo")
    val configDir = File(xdg("XDG_CONFIG_HOME", ".config"), "spowlo")
    val cacheDir = File(xdg("XDG_CACHE_HOME", ".cache"), "spowlo")

    private val isWindows = System.getProperty("os.name").lowercase().contains("win")

    val runtimeDir = File(dataDir, "runtime")
    val venvDir = File(runtimeDir, "venv")
    val venvBin = File(venvDir, if (isWindows) "Scripts" else "bin")
    val venvPython = File(venvBin, if (isWindows) "python.exe" else "python")
    val runnerFile = File(runtimeDir, "spowlo_runner.py")
    val constraintsFile = File(runtimeDir, "constraints.txt")

    val spotdlHome = File(dataDir, "home")
    val spotdlTempDir = File(spotdlHome, ".config/spotdl/temp")
    val tmpDir = File(cacheDir, "tmp")
    val metadataDir = File(cacheDir, "spotdl_meta")

    val settingsFile = File(configDir, "settings.json")
    val coreStoreFile = File(configDir, "core.json")
    val libraryFile = File(dataDir, "library.db")

    val cookiesDir = File(dataDir, "cookies")
    val youtubeCookiesFile = File(cookiesDir, "youtube.txt")

    val defaultDownloadDir = File(File(home, "Music"), "Spowlo")

    fun ensure() {
        listOf(dataDir, configDir, cacheDir, runtimeDir, spotdlHome, tmpDir, metadataDir, cookiesDir)
            .forEach { it.mkdirs() }
    }
}

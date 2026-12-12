package com.bobbyesp.desktop

/**
 * spotDL keeps intermediate files under its own home directory and ignores
 * TMPDIR. They are only needed while a download runs.
 */
internal object SpotDLTemp {

    fun clear() {
        val dir = DesktopConfig.spotdlTempDir
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { entry ->
            runCatching { entry.deleteRecursively() }
        }
    }
}

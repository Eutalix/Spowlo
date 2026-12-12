package com.bobbyesp.desktop

import com.bobbyesp.core.Log
import java.io.File

/**
 * Cache-only cleanup for the app-owned browser profiles. Cookies, keys and
 * sessions stay untouched, only regenerable directories are removed.
 */
internal object BrowserCache {

    private const val TAG = "BrowserCache"

    private val FIREFOX_DIRS = listOf(
        "cache2",
        "startupCache",
        "security_state",
        "datareporting",
        "crashes",
        "saved-telemetry-pings",
        "shader-cache",
        "thumbnails",
        "safebrowsing",
    )

    private val FIREFOX_FILES = listOf(
        "favicons.sqlite",
        "favicons.sqlite-wal",
        "favicons.sqlite-shm",
    )

    private val CHROMIUM_DIRS = listOf(
        "Default/Cache",
        "Default/Code Cache",
        "Default/GPUCache",
        "Default/Service Worker/CacheStorage",
        "Default/Application Cache",
        "ShaderCache",
        "GrShaderCache",
    )

    private val FIREFOX_USER_JS = """
        user_pref("browser.cache.disk.enable", false);
        user_pref("browser.cache.disk_cache_ssl", false);
        user_pref("browser.cache.offline.enable", false);
        user_pref("toolkit.telemetry.enabled", false);
        user_pref("toolkit.telemetry.unified", false);
        user_pref("datareporting.healthreport.uploadEnabled", false);
        user_pref("datareporting.policy.dataSubmissionEnabled", false);
        user_pref("browser.ping-centre.telemetry", false);
    """.trimIndent() + "\n"

    fun prepare(family: BrowserFamily, profile: File) {
        if (family != BrowserFamily.FIREFOX) return
        runCatching {
            profile.mkdirs()
            val file = File(profile, "user.js")
            if (!file.isFile || file.readText() != FIREFOX_USER_JS) {
                file.writeText(FIREFOX_USER_JS)
            }
        }.onFailure { Log.w(TAG, "Could not write Firefox user.js: ${it.message}") }
    }

    fun prune(family: BrowserFamily, profile: File) {
        val dirs = when (family) {
            BrowserFamily.FIREFOX -> FIREFOX_DIRS
            BrowserFamily.CHROMIUM -> CHROMIUM_DIRS
        }
        dirs.forEach { relative ->
            val dir = File(profile, relative)
            if (dir.exists()) {
                runCatching { dir.deleteRecursively() }
                    .onFailure { Log.w(TAG, "Could not delete ${dir.name}: ${it.message}") }
            }
        }
        if (family == BrowserFamily.FIREFOX) {
            FIREFOX_FILES.forEach { name ->
                runCatching { File(profile, name).delete() }
                    .onFailure { Log.w(TAG, "Could not delete $name: ${it.message}") }
            }
        }
    }

    fun familyOf(profile: File): BrowserFamily? = when {
        profile.name.endsWith("-firefox") -> BrowserFamily.FIREFOX
        profile.name.endsWith("-chromium") -> BrowserFamily.CHROMIUM
        else -> null
    }
}

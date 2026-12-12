package com.bobbyesp.spowlo.features.spotify_api.data.remote.web

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads and clears the Spotify cookies held by the app's WebView. */
object SpotifyUserSessionAndroid : SpotifyUserSession.Platform {

    private const val COOKIE_URL = "https://open.spotify.com"

    fun init() {
        CookieManager.getInstance().setAcceptCookie(true)
    }

    override suspend fun sessionCookieHeader(): String? =
        withContext(Dispatchers.Main.immediate) {
            val cookies = CookieManager.getInstance().getCookie(COOKIE_URL) ?: return@withContext null
            cookies.takeIf { it.contains("sp_dc=") }
        }

    override suspend fun clearCookies() = withContext(Dispatchers.Main.immediate) {
        val manager = CookieManager.getInstance()
        listOf("open.spotify.com", "accounts.spotify.com").forEach { host ->
            val url = "https://$host"
            manager.getCookie(url)?.split(';')?.forEach { cookie ->
                val name = cookie.substringBefore('=').trim()
                if (name.isEmpty()) return@forEach
                manager.setCookie(url, "$name=; Max-Age=0; Path=/")
                manager.setCookie(url, "$name=; Max-Age=0; Path=/; Domain=.spotify.com")
            }
        }
        manager.flush()
    }
}

package com.bobbyesp.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SpotifyBrowserLogin {
    private const val LOGIN_URL =
        "https://accounts.spotify.com/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
    private const val SERVICE = "spotify"

    suspend fun signIn(forceOpen: Boolean = false, onBrowser: (String) -> Unit): String? {
        val result = BrowserEngine.signIn(
            service = SERVICE,
            loginUrl = LOGIN_URL,
            forceOpen = forceOpen,
            authCookieNames = setOf("sp_dc"),
            onBrowser = onBrowser,
            wantsEmail = false,
            isSignedIn = { cookies ->
                cookies.any {
                    it.name == "sp_dc" &&
                        it.domain.contains("spotify.com") &&
                        it.value.isNotBlank()
                }
            },
        ) ?: return null
        return result.cookies.firstOrNull {
            it.name == "sp_dc" && it.domain.contains("spotify.com")
        }?.value
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        BrowserProfiles.clear(SERVICE)
    }
}

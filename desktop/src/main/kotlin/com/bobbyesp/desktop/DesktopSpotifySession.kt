package com.bobbyesp.desktop

import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyUserSession

object DesktopSpotifySession : SpotifyUserSession.Platform {
    override suspend fun sessionCookieHeader(): String? {
        val cookie = SettingsStore.value.spDc.trim()
        return if (cookie.isBlank()) null else "sp_dc=$cookie"
    }

    override suspend fun clearCookies() {
        SettingsStore.update { it.copy(spDc = "") }
    }
}

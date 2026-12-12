package com.bobbyesp.desktop

import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.SpotifyWebTransport
import com.bobbyesp.spowlo.features.spotify_api.data.remote.web.WebResponse
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Spotify accepts OkHttp's TLS stack on desktop, the JVM URLConnection one gets 403. */
object OkHttpSpotifyTransport : SpotifyWebTransport.Impl {

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/141.0.0.0 Safari/537.36"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun fetch(url: String, headers: Map<String, String>): WebResponse {
        val request = Request.Builder().url(url).apply {
            if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                header("User-Agent", USER_AGENT)
            }
            headers.forEach { (name, value) -> header(name, value) }
        }.build()
        return client.newCall(request).execute().use {
            WebResponse(it.code, it.body?.string().orEmpty())
        }
    }
}

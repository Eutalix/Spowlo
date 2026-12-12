package com.bobbyesp.spowlo.features.spotify_api.data.remote.web

import com.bobbyesp.core.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class WebResponse(val code: Int, val body: String)

/** Android swaps [impl] for a WebView, other platforms use the HTTP fallback. */
object SpotifyWebTransport {

    private const val TAG = "SpotifyWebTransport"

    fun interface Impl {
        suspend fun fetch(url: String, headers: Map<String, String>): WebResponse
    }

    @Volatile
    var impl: Impl? = null

    @Volatile
    private var implFailed = false

    fun reset() {
        implFailed = false
    }

    suspend fun fetch(
        url: String,
        headers: Map<String, String>,
    ): WebResponse {
        val current = impl
        if (current != null && !implFailed) {
            try {
                return current.fetch(url, headers)
            } catch (cancelled: CancellationException) {
                // A superseded search is not a broken transport.
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Custom transport failed, falling back to HTTP: ${error.message}")
                implFailed = true
            }
        }
        return withContext(Dispatchers.IO) { fetchWithUrlConnection(url, headers) }
    }

    internal fun fetchWithUrlConnection(
        url: String,
        headers: Map<String, String>,
    ): WebResponse {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }

            val code = connection.responseCode
            val body = runCatching {
                (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.use { it.readBytes().toString(Charsets.UTF_8) }
                    .orEmpty()
            }.getOrDefault("")
            WebResponse(code, body)
        } finally {
            connection.disconnect()
        }
    }
}

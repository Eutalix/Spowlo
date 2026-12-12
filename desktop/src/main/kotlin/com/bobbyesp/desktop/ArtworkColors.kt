package com.bobbyesp.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** Vibrant colour of an artwork, used to tint metadata pages the way the Android build does. */
object ArtworkColors {
    private val client = OkHttpClient()
    private val cache = HashMap<String, Color?>()

    suspend fun seed(url: String): Color? = withContext(Dispatchers.IO) {
        synchronized(cache) { if (cache.containsKey(url)) return@withContext cache[url] }
        val color = runCatching { download(url) }.getOrNull()
        synchronized(cache) { cache[url] = color }
        color
    }

    private fun download(url: String): Color? {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            val image = ImageIO.read(ByteArrayInputStream(body.bytes())) ?: return null
            return vibrant(image)
        }
    }

    private fun vibrant(image: BufferedImage): Color? {
        val size = 40
        val scaled = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
        val graphics = scaled.createGraphics()
        graphics.setRenderingHint(
            RenderingHints.KEY_INTERPOLATION,
            RenderingHints.VALUE_INTERPOLATION_BILINEAR,
        )
        graphics.drawImage(image, 0, 0, size, size, null)
        graphics.dispose()

        val buckets = 24
        val weight = FloatArray(buckets)
        val red = FloatArray(buckets)
        val green = FloatArray(buckets)
        val blue = FloatArray(buckets)

        for (y in 0 until size) {
            for (x in 0 until size) {
                val rgb = scaled.getRGB(x, y)
                val r = (rgb shr 16 and 0xFF) / 255f
                val g = (rgb shr 8 and 0xFF) / 255f
                val b = (rgb and 0xFF) / 255f
                val max = maxOf(r, g, b)
                val min = minOf(r, g, b)
                val saturation = if (max <= 0f) 0f else (max - min) / max
                if (saturation < 0.18f || max < 0.12f) continue
                val bucket = ((hue(r, g, b) / 360f) * buckets).toInt().coerceIn(0, buckets - 1)
                weight[bucket] += saturation * (0.4f + max)
                red[bucket] += r * saturation
                green[bucket] += g * saturation
                blue[bucket] += b * saturation
            }
        }

        val best = weight.indices.maxByOrNull { weight[it] } ?: return null
        if (weight[best] <= 0f) return null
        return Color(
            red = (red[best] / weight[best]).coerceIn(0f, 1f),
            green = (green[best] / weight[best]).coerceIn(0f, 1f),
            blue = (blue[best] / weight[best]).coerceIn(0f, 1f),
        )
    }

    private fun hue(r: Float, g: Float, b: Float): Float {
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        if (delta == 0f) return 0f
        val hue = when (max) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        return if (hue < 0f) hue + 360f else hue
    }
}

@Composable
fun rememberArtworkSeed(url: String?): Color? {
    val state = produceState<Color?>(null, url) {
        value = if (url.isNullOrBlank()) null else ArtworkColors.seed(url)
    }
    return state.value
}

/** Shifts a seed colour to a lightness that stays readable on the current surface. */
fun Color.atLightness(lightness: Float): Color {
    val hsb = java.awt.Color.RGBtoHSB(
        (red * 255).toInt().coerceIn(0, 255),
        (green * 255).toInt().coerceIn(0, 255),
        (blue * 255).toInt().coerceIn(0, 255),
        null,
    )
    val rgb = java.awt.Color.HSBtoRGB(hsb[0], hsb[1].coerceAtLeast(0.15f), lightness.coerceIn(0f, 1f))
    return Color(0xFF000000 or (rgb.toLong() and 0xFFFFFF))
}

/** Rebuilds the accent colours of the page from its artwork, like the Android metadata theme. */
@Composable
fun ArtworkColorTheme(seed: Color?, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    if (seed == null) {
        content()
        return
    }
    val dark = base.background.luminance() < 0.5f
    val primary = seed.atLightness(if (dark) 0.72f else 0.38f)
    val container = seed.atLightness(if (dark) 0.26f else 0.86f)
    MaterialTheme(
        colorScheme = base.copy(
            primary = primary,
            onPrimary = if (primary.luminance() > 0.5f) Color(0xFF06222B) else Color.White,
            primaryContainer = container,
            onPrimaryContainer = if (container.luminance() > 0.5f) Color(0xFF06222B) else Color(0xFFE3F5FF),
        ),
        content = content,
    )
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> "%.0f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "%.0f KB".format(bytes / 1_000.0)
    else -> "$bytes B"
}

private const val CONTAINER_OVERHEAD = 1.05

fun estimateDownloadBytes(durationMs: Long): Long {
    if (durationMs <= 0) return 0
    val settings = SettingsStore.value
    val kbps = when (settings.audioFormat) {
        "flac", "wav" -> 900L
        "opus", "ogg" -> 160L
        else -> settings.bitrate.removeSuffix("k").toLongOrNull() ?: 320L
    }
    return (durationMs / 1000.0 * kbps * 1000 / 8 * CONTAINER_OVERHEAD).toLong()
}

fun freeDiskBytes(): Long = runCatching {
    java.io.File(SettingsStore.value.downloadDir).usableSpace
}.getOrDefault(0L)

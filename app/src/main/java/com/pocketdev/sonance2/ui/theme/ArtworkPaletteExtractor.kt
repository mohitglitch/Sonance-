package com.pocketdev.sonance2.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Controlled, contrast-safe palette derived from the currently playing album artwork.
 * Falls back cleanly to Sonance's active theme whenever artwork is absent or monochrome.
 */
data class DynamicArtworkPalette(
    val accent: Color,
    val backgroundTop: Color,
    val backgroundMid: Color,
    val backgroundBottom: Color,
    val lyricHighlight: Color,
    val isFromArtwork: Boolean
)

object ArtworkPaletteExtractor {

    private val cache = LruCache<String, IntArray>(64)

    fun fallbackPalette(colors: SonanceColors): DynamicArtworkPalette = DynamicArtworkPalette(
        accent = colors.accent,
        backgroundTop = colors.backgroundTop,
        backgroundMid = colors.backgroundMid,
        backgroundBottom = colors.backgroundBottom,
        lyricHighlight = colors.accent,
        isFromArtwork = false
    )

    suspend fun extractPalette(
        context: Context,
        artworkUrl: String?,
        fallback: SonanceColors
    ): DynamicArtworkPalette {
        val cleanUrl = artworkUrl?.trim().orEmpty()
        if (cleanUrl.isBlank()) return fallbackPalette(fallback)

        val cached = synchronized(cache) { cache.get(cleanUrl) }
        if (cached != null) {
            return buildSafePalette(cached[0], cached[1], fallback)
        }

        val rawPair = withContext(Dispatchers.IO) {
            runCatching {
                val loader = ImageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(cleanUrl)
                    .size(Size(72, 72))
                    .allowHardware(false)
                    .build()
                val res = loader.execute(req) as? SuccessResult ?: return@runCatching null
                val bitmap = (res.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                extractSeedColorsFromBitmap(bitmap)
            }.getOrNull()
        } ?: return fallbackPalette(fallback)

        synchronized(cache) {
            cache.put(cleanUrl, rawPair)
        }
        return buildSafePalette(rawPair[0], rawPair[1], fallback)
    }

    /**
     * Pure, deterministic pixel bucket extractor: returns `[vibrantAccentArgb, deepBgArgb]`.
     */
    internal fun extractSeedColorsFromBitmap(bitmap: Bitmap): IntArray {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return extractSeedColorsFromPixels(pixels)
    }

    internal fun extractSeedColorsFromPixels(pixels: IntArray): IntArray {
        if (pixels.isEmpty()) return intArrayOf(0xFF5C89D6.toInt(), 0xFF141B26.toInt())

        // 12 hue buckets (30 deg each) + luminance-weighted scoring
        val bucketCount = IntArray(12)
        val bucketR = LongArray(12)
        val bucketG = LongArray(12)
        val bucketB = LongArray(12)
        val bucketSatScore = DoubleArray(12)

        var totalR = 0L
        var totalG = 0L
        var totalB = 0L
        var validPixels = 0

        val hsv = FloatArray(3)
        val step = (pixels.size / 1200).coerceAtLeast(1)

        var i = 0
        while (i < pixels.size) {
            val px = pixels[i]
            val alpha = (px ushr 24) and 0xFF
            if (alpha >= 200) {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                totalR += r
                totalG += g
                totalB += b
                validPixels++

                AndroidColor.RGBToHSV(r, g, b, hsv)
                val sat = hsv[1]
                val value = hsv[2]
                // Ignore near-black and near-white neutral pixels for vibrant accent selection
                if (sat >= 0.18f && value in 0.16f..0.95f) {
                    val bucket = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                    bucketCount[bucket] = bucketCount[bucket] + 1
                    bucketR[bucket] = bucketR[bucket] + r.toLong()
                    bucketG[bucket] = bucketG[bucket] + g.toLong()
                    bucketB[bucket] = bucketB[bucket] + b.toLong()
                    bucketSatScore[bucket] = bucketSatScore[bucket] + (sat * 1.4 + value * 0.6)
                }
            }
            i += step
        }

        val bestBucket = (0 until 12)
            .filter { bucketCount[it] >= 3 }
            .maxByOrNull { bucketSatScore[it] }

        val vibrantArgb = if (bestBucket != null) {
            val c = bucketCount[bestBucket].toLong()
            AndroidColor.rgb(
                (bucketR[bestBucket] / c).toInt(),
                (bucketG[bestBucket] / c).toInt(),
                (bucketB[bestBucket] / c).toInt()
            )
        } else if (validPixels > 0) {
            AndroidColor.rgb(
                (totalR / validPixels).toInt(),
                (totalG / validPixels).toInt(),
                (totalB / validPixels).toInt()
            )
        } else {
            0xFF5C89D6.toInt()
        }

        val avgArgb = if (validPixels > 0) {
            AndroidColor.rgb(
                (totalR / validPixels).toInt(),
                (totalG / validPixels).toInt(),
                (totalB / validPixels).toInt()
            )
        } else {
            vibrantArgb
        }

        return intArrayOf(vibrantArgb, avgArgb)
    }

    /**
     * Clamps saturation and brightness so artwork colors never produce neon eye-strain or
     * unreadable white-on-white / dark-on-dark controls.
     */
    internal fun buildSafePalette(
        rawAccentArgb: Int,
        rawBgArgb: Int,
        fallback: SonanceColors
    ): DynamicArtworkPalette {
        val accentHsv = FloatArray(3)
        AndroidColor.colorToHSV(rawAccentArgb, accentHsv)

        // Clamp accent for crisp readability on dark/cinematic player surfaces
        val clampedAccentSat = accentHsv[1].coerceIn(0.32f, 0.72f)
        val clampedAccentVal = if (fallback.isDark) {
            accentHsv[2].coerceIn(0.62f, 0.88f)
        } else {
            accentHsv[2].coerceIn(0.42f, 0.68f)
        }
        val safeAccent = Color(AndroidColor.HSVToColor(floatArrayOf(accentHsv[0], clampedAccentSat, clampedAccentVal)))

        val bgHsv = FloatArray(3)
        AndroidColor.colorToHSV(rawBgArgb, bgHsv)
        val bgHue = if (bgHsv[1] > 0.14f) bgHsv[0] else accentHsv[0]
        val bgSat = bgHsv[1].coerceIn(0.24f, 0.56f)

        val topBg = when {
            fallback.isAmoled -> Color(AndroidColor.HSVToColor(floatArrayOf(bgHue, bgSat * 0.75f, 0.16f)))
            fallback.isDark -> Color(AndroidColor.HSVToColor(floatArrayOf(bgHue, bgSat, 0.24f)))
            else -> Color(AndroidColor.HSVToColor(floatArrayOf(bgHue, (bgSat * 0.24f).coerceIn(0.05f, 0.16f), 0.96f)))
        }

        val midBg = when {
            fallback.isAmoled -> Color(AndroidColor.HSVToColor(floatArrayOf(bgHue, bgSat * 0.55f, 0.08f)))
            fallback.isDark -> Color(AndroidColor.HSVToColor(floatArrayOf(bgHue, bgSat * 0.78f, 0.14f)))
            else -> Color(AndroidColor.HSVToColor(floatArrayOf(bgHue, (bgSat * 0.26f).coerceIn(0.06f, 0.18f), 0.93f)))
        }

        val bottomBg = when {
            fallback.isAmoled -> Color(0xFF000000)
            fallback.isDark -> Color(AndroidColor.HSVToColor(floatArrayOf(bgHue, bgSat * 0.55f, 0.07f)))
            else -> Color(AndroidColor.HSVToColor(floatArrayOf(bgHue, (bgSat * 0.18f).coerceIn(0.04f, 0.14f), 0.90f)))
        }

        val lyricHi = if (fallback.isDark) {
            Color(
                AndroidColor.HSVToColor(
                    floatArrayOf(accentHsv[0], accentHsv[1].coerceIn(0.22f, 0.58f), 0.94f)
                )
            )
        } else {
            Color(
                AndroidColor.HSVToColor(
                    floatArrayOf(accentHsv[0], accentHsv[1].coerceIn(0.48f, 0.80f), 0.44f)
                )
            )
        }

        return DynamicArtworkPalette(
            accent = safeAccent,
            backgroundTop = topBg,
            backgroundMid = midBg,
            backgroundBottom = bottomBg,
            lyricHighlight = lyricHi,
            isFromArtwork = true
        )
    }
}

@Composable
fun rememberDynamicArtworkPalette(
    artworkUrl: String?,
    fallbackOverride: SonanceColors? = null
): DynamicArtworkPalette {
    val context = LocalContext.current
    val fallback = fallbackOverride ?: SonanceTheme.colors
    var palette by remember(artworkUrl, fallback.isDark, fallback.isAmoled) {
        mutableStateOf(ArtworkPaletteExtractor.fallbackPalette(fallback))
    }

    LaunchedEffect(artworkUrl, fallback.isDark, fallback.isAmoled) {
        palette = if (artworkUrl.isNullOrBlank()) {
            ArtworkPaletteExtractor.fallbackPalette(fallback)
        } else {
            ArtworkPaletteExtractor.extractPalette(context, artworkUrl, fallback)
        }
    }
    return if (!palette.isFromArtwork) {
        ArtworkPaletteExtractor.fallbackPalette(fallback)
    } else {
        palette
    }
}

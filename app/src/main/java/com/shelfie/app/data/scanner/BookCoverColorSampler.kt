package com.shelfie.app.data.scanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.shelfie.app.data.remote.awaitResponse
import com.shelfie.app.data.remote.runCancellableCatching
import com.shelfie.app.domain.matching.ColorSimilarity
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import okhttp3.Request

class BookCoverColorSampler(httpClient: OkHttpClient) {
    private val coverClient: OkHttpClient =
        httpClient
            .newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()

    private val colorCache = ConcurrentHashMap<String, Int>()

    suspend fun fetchCoverColors(coverUrls: List<String>, maxConcurrentFetch: Int = 5): Map<String, Int> =
        coroutineScope {
            val distinctUrls = coverUrls.filter { it.isNotBlank() }.distinct().take(maxConcurrentFetch)
            val entries =
                distinctUrls
                    .map { url ->
                        async(Dispatchers.IO) {
                            val cached = colorCache[url]
                            if (cached != null) {
                                return@async url to cached
                            }
                            val sampled = downloadAndSampleCoverRgb(url)
                            if (sampled != null) {
                                colorCache[url] = sampled
                                url to sampled
                            } else {
                                null
                            }
                        }
                    }.awaitAll()
            entries.filterNotNull().toMap()
        }

    private suspend fun downloadAndSampleCoverRgb(url: String): Int? = runCancellableCatching {
        val request =
            Request
                .Builder()
                .url(url)
                .header("User-Agent", "ShelfieAndroid/1.0 (https://github.com/jnmbk/shelfie)")
                .build()
        coverClient.newCall(request).awaitResponse().use { response ->
            if (!response.isSuccessful) return@use null
            val bytes = response.body?.bytes() ?: return@use null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@use null

            val options =
                BitmapFactory.Options().apply {
                    inSampleSize = max(1, min(bounds.outWidth, bounds.outHeight) / 48)
                }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@use null
            try {
                sampleDominantRgbFromBitmap(
                    bitmap = bitmap,
                    left = 0,
                    top = 0,
                    right = bitmap.width,
                    bottom = bitmap.height
                )
            } finally {
                bitmap.recycle()
            }
        }
    }.getOrNull()

    companion object {
        /**
         * Samples a uniform grid of pixels from a region of [bitmap] (clamped to bounds)
         * and extracts its dominant RGB color via [ColorSimilarity.dominantColorFromRgbSamples].
         */
        fun sampleDominantRgbFromBitmap(
            bitmap: Bitmap,
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
            gridSteps: Int = 14
        ): Int? {
            if (bitmap.width <= 0 || bitmap.height <= 0) return null
            val safeLeft = left.coerceIn(0, bitmap.width - 1)
            val safeTop = top.coerceIn(0, bitmap.height - 1)
            val safeRight = right.coerceIn(safeLeft + 1, bitmap.width)
            val safeBottom = bottom.coerceIn(safeTop + 1, bitmap.height)

            val regionWidth = safeRight - safeLeft
            val regionHeight = safeBottom - safeTop
            val stepX = max(1, regionWidth / gridSteps)
            val stepY = max(1, regionHeight / gridSteps)

            val samples = ArrayList<Int>(gridSteps * gridSteps)
            var y = safeTop
            while (y < safeBottom) {
                var x = safeLeft
                while (x < safeRight) {
                    samples.add(bitmap.getPixel(x, y))
                    x += stepX
                }
                y += stepY
            }
            if (samples.isEmpty()) return null
            return ColorSimilarity.dominantColorFromRgbSamples(samples.toIntArray())
        }
    }
}

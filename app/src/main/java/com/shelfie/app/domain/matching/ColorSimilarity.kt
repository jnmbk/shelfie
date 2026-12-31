package com.shelfie.app.domain.matching

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object ColorSimilarity {
    private const val MAX_REDMEAN_DISTANCE = 764.8339f

    fun rgb(red: Int, green: Int, blue: Int): Int = ((red.coerceIn(0, 255) and 0xFF) shl 16) or
        ((green.coerceIn(0, 255) and 0xFF) shl 8) or
        (blue.coerceIn(0, 255) and 0xFF)

    fun parseHexRgb(hex: String?): Int? {
        if (hex.isNullOrBlank()) return null
        val cleaned = hex.trim().removePrefix("#")
        if (cleaned.length != 6) return null
        return cleaned.toIntOrNull(16)
    }

    /**
     * Computes a dominant representative RGB color from a sample of ARGB/RGB pixels.
     * When chromatic pixels make up at least 25% of the sample, colorful buckets are preferred
     * over ink-like black/white pixels so book spine/cover background hues stand out.
     */
    fun dominantColorFromRgbSamples(samples: IntArray): Int? {
        if (samples.isEmpty()) return null

        val bucketCounts = HashMap<Int, Int>()
        val bucketRedSum = HashMap<Int, Long>()
        val bucketGreenSum = HashMap<Int, Long>()
        val bucketBlueSum = HashMap<Int, Long>()
        val bucketChromatic = HashMap<Int, Boolean>()

        var chromaticTotal = 0

        for (pixel in samples) {
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF

            val hsv = rgbToHsv(r, g, b)
            val isChromatic = hsv[1] >= 0.22f && hsv[2] in 0.14f..0.95f
            if (isChromatic) chromaticTotal++

            val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            bucketCounts[key] = (bucketCounts[key] ?: 0) + 1
            bucketRedSum[key] = (bucketRedSum[key] ?: 0L) + r
            bucketGreenSum[key] = (bucketGreenSum[key] ?: 0L) + g
            bucketBlueSum[key] = (bucketBlueSum[key] ?: 0L) + b
            if (isChromatic) {
                bucketChromatic[key] = true
            }
        }

        val preferChromatic = chromaticTotal.toFloat() / samples.size.toFloat() >= 0.25f

        val winningKey =
            bucketCounts.entries
                .maxByOrNull { (key, count) ->
                    val boost = if (preferChromatic && bucketChromatic[key] == true) 1.65f else 1.0f
                    count * boost
                }?.key ?: return null

        val count = bucketCounts[winningKey] ?: return null
        val avgR = ((bucketRedSum[winningKey] ?: 0L) / count).toInt()
        val avgG = ((bucketGreenSum[winningKey] ?: 0L) / count).toInt()
        val avgB = ((bucketBlueSum[winningKey] ?: 0L) / count).toInt()
        return rgb(avgR, avgG, avgB)
    }

    /**
     * Returns perceptual similarity in [0f, 1f] between two 24-bit RGB colors,
     * combining redmean-weighted RGB distance with lighting-tolerant HSV hue/saturation similarity.
     */
    fun similarity(rgbA: Int, rgbB: Int): Float {
        val rA = (rgbA shr 16) and 0xFF
        val gA = (rgbA shr 8) and 0xFF
        val bA = rgbA and 0xFF

        val rB = (rgbB shr 16) and 0xFF
        val gB = (rgbB shr 8) and 0xFF
        val bB = rgbB and 0xFF

        val rMean = (rA + rB) / 2.0f
        val dR = (rA - rB).toFloat()
        val dG = (gA - gB).toFloat()
        val dB = (bA - bB).toFloat()

        val redmeanDist =
            sqrt(
                (2.0f + rMean / 256.0f) * dR * dR +
                    4.0f * dG * dG +
                    (2.0f + (255.0f - rMean) / 256.0f) * dB * dB
            )
        val rgbSimilarity = (1.0f - (redmeanDist / MAX_REDMEAN_DISTANCE)).coerceIn(0f, 1f)

        val hsvA = rgbToHsv(rA, gA, bA)
        val hsvB = rgbToHsv(rB, gB, bB)

        val bothChromatic = hsvA[1] >= 0.18f && hsvB[1] >= 0.18f && hsvA[2] >= 0.12f && hsvB[2] >= 0.12f
        if (!bothChromatic) {
            return rgbSimilarity
        }

        val rawHueDiff = abs(hsvA[0] - hsvB[0])
        val hueDiff = min(rawHueDiff, 360f - rawHueDiff) / 180f
        val satDiff = abs(hsvA[1] - hsvB[1])
        val valDiff = abs(hsvA[2] - hsvB[2])

        val hsvSimilarity = (1.0f - (0.65f * hueDiff + 0.20f * satDiff + 0.15f * valDiff)).coerceIn(0f, 1f)
        return (0.50f * rgbSimilarity + 0.50f * hsvSimilarity).coerceIn(0f, 1f)
    }

    private fun rgbToHsv(r: Int, g: Int, b: Int): FloatArray {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f

        val maxVal = max(rf, max(gf, bf))
        val minVal = min(rf, min(gf, bf))
        val delta = maxVal - minVal

        val hue =
            when {
                delta == 0f -> 0f
                maxVal == rf -> 60f * (((gf - bf) / delta) % 6f)
                maxVal == gf -> 60f * (((bf - rf) / delta) + 2f)
                else -> 60f * (((rf - gf) / delta) + 4f)
            }.let { if (it < 0f) it + 360f else it }

        val sat = if (maxVal == 0f) 0f else delta / maxVal
        return floatArrayOf(hue, sat, maxVal)
    }
}

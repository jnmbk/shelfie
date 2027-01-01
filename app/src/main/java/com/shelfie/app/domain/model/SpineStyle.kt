package com.shelfie.app.domain.model

import kotlin.math.pow

/**
 * Pure helpers for the 3D spine shelf view: deterministic book sizes, spine colors and
 * WCAG-based text colors. Colors are plain 0xRRGGBB integers (alpha ignored).
 */
object SpineStyle {
    const val MIN_WIDTH_DP = 30
    const val MAX_WIDTH_DP = 46
    const val MIN_HEIGHT_DP = 104
    const val MAX_HEIGHT_DP = 136

    private const val WHITE = 0xFFFFFF
    private const val NEAR_BLACK = 0x1B1B1B

    val FALLBACK_PALETTE: IntArray =
        intArrayOf(
            0x8C3B2E,
            0x2F5D62,
            0x3E4C7A,
            0x6B4E71,
            0x4F6F3D,
            0xB5813A,
            0x5B5F67,
            0x9A4F5E,
            0x2E6B55,
            0x7A5A3A
        )

    fun stableHash(seed: String): Int {
        var hash = 17
        for (ch in seed) {
            hash = hash * 31 + ch.code
        }
        return hash and Int.MAX_VALUE
    }

    fun widthDp(seed: String): Int {
        val range = MAX_WIDTH_DP - MIN_WIDTH_DP + 1
        return MIN_WIDTH_DP + (stableHash("w$seed") % range)
    }

    fun heightDp(seed: String): Int {
        val range = MAX_HEIGHT_DP - MIN_HEIGHT_DP + 1
        return MIN_HEIGHT_DP + (stableHash("h$seed") % range)
    }

    /** Uses the cached dominant cover color, or a deterministic palette color when unavailable. */
    fun spineColorRgb(coverColorRgb: Int?, seed: String): Int =
        coverColorRgb?.and(WHITE) ?: FALLBACK_PALETTE[stableHash(seed) % FALLBACK_PALETTE.size]

    fun relativeLuminance(rgb: Int): Double {
        fun channel(value: Int): Double {
            val c = value / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        val r = channel((rgb shr 16) and 0xFF)
        val g = channel((rgb shr 8) and 0xFF)
        val b = channel(rgb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(first: Int, second: Int): Double {
        val a = relativeLuminance(first)
        val b = relativeLuminance(second)
        val lighter = maxOf(a, b)
        val darker = minOf(a, b)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /** Picks white or near-black text, whichever has the higher contrast against [backgroundRgb]. */
    fun contrastingTextRgb(backgroundRgb: Int): Int {
        val bg = backgroundRgb and WHITE
        return if (contrastRatio(bg, WHITE) >= contrastRatio(bg, NEAR_BLACK)) WHITE else NEAR_BLACK
    }
}

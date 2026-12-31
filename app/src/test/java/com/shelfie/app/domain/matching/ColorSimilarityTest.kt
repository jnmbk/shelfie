package com.shelfie.app.domain.matching

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSimilarityTest {
    @Test
    fun `parses valid hex RGB values and rejects malformed input`() {
        assertEquals(0x8C3B2B, ColorSimilarity.parseHexRgb("#8C3B2B"))
        assertEquals(0x112233, ColorSimilarity.parseHexRgb("112233"))
        assertNull(ColorSimilarity.parseHexRgb("#FFF"))
        assertNull(ColorSimilarity.parseHexRgb(null))
    }

    @Test
    fun `ranks similar hues significantly higher than opposing colors`() {
        val burgundySpine = ColorSimilarity.rgb(128, 36, 40)
        val brightRedCover = ColorSimilarity.rgb(185, 48, 42)
        val cobaltBlueCover = ColorSimilarity.rgb(28, 72, 185)

        val redMatch = ColorSimilarity.similarity(burgundySpine, brightRedCover)
        val blueMismatch = ColorSimilarity.similarity(burgundySpine, cobaltBlueCover)

        assertTrue("Expected burgundy vs red ($redMatch) to be >= 0.72", redMatch >= 0.72f)
        assertTrue("Expected red match ($redMatch) >> blue mismatch ($blueMismatch)", redMatch - blueMismatch >= 0.25f)
    }

    @Test
    fun `prefers chromatic spine background over black text ink when chromatic pixels are prevalent`() {
        val crimson = ColorSimilarity.rgb(165, 32, 42)
        val darkInk = ColorSimilarity.rgb(18, 18, 18)

        // 55% dark ink/shadow pixels and 45% crimson spine pixels
        val samples =
            IntArray(20) { index ->
                if (index < 11) darkInk else crimson
            }

        val dominant = ColorSimilarity.dominantColorFromRgbSamples(samples)
        assertTrue(dominant != null)
        assertTrue(ColorSimilarity.similarity(dominant!!, crimson) >= 0.90f)
    }

    @Test
    fun `retains dark dominant color when spine is genuinely black with white lettering`() {
        val nearBlack = ColorSimilarity.rgb(20, 20, 24)
        val whiteText = ColorSimilarity.rgb(240, 240, 240)

        val samples =
            IntArray(20) { index ->
                if (index < 16) nearBlack else whiteText
            }

        val dominant = ColorSimilarity.dominantColorFromRgbSamples(samples)
        assertTrue(dominant != null)
        assertTrue(ColorSimilarity.similarity(dominant!!, nearBlack) >= 0.95f)
    }
}

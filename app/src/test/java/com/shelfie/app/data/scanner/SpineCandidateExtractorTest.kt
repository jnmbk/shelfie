package com.shelfie.app.data.scanner

import com.shelfie.app.domain.matching.ColorSimilarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpineCandidateExtractorTest {
    @Test
    fun `filters publisher imprints and extracts title with author hint`() {
        val blocks =
            listOf(
                OcrBlock(
                    text = "YAPI KREDİ YAYINLARI",
                    left = 10,
                    top = 10,
                    right = 100,
                    bottom = 30,
                    rotationDegrees = 270
                ),
                OcrBlock(
                    text = "Sabahattin Ali - Kürk Mantolu Madonna",
                    left = 10,
                    top = 100,
                    right = 300,
                    bottom = 140,
                    rotationDegrees = 270
                ),
                OcrBlock(
                    text = "PENGUIN CLASSICS",
                    left = 10,
                    top = 210,
                    right = 150,
                    bottom = 240,
                    rotationDegrees = 270
                ),
                OcrBlock(
                    text = "Crime and Punishment",
                    left = 10,
                    top = 300,
                    right = 260,
                    bottom = 335,
                    rotationDegrees = 270
                )
            )

        val candidates = SpineCandidateExtractor.extractCandidates(blocks)

        assertEquals(2, candidates.size)
        assertFalse(candidates.any { it.queryTitle.contains("YAPI", ignoreCase = true) })
        assertFalse(candidates.any { it.queryTitle.contains("PENGUIN", ignoreCase = true) })

        val madonna = candidates.first { it.queryTitle.contains("Madonna") }
        assertEquals("Kürk Mantolu Madonna", madonna.queryTitle)
        assertEquals("Sabahattin Ali", madonna.authorHint)
    }

    @Test
    fun `keeps touching adjacent books of different spine colors separate while merging same-spine stacked lines`() {
        val pink = ColorSimilarity.rgb(210, 155, 185)
        val purple = ColorSimilarity.rgb(120, 75, 115)
        val white = ColorSimilarity.rgb(235, 232, 228)
        val navy = ColorSimilarity.rgb(34, 34, 46)

        val blocks =
            listOf(
                // Three touching books on top shelf (different spine colors, 2px vertical gaps in 270° rotated image)
                OcrBlock(
                    text = "İSLAM DİNİ",
                    left = 100,
                    top = 100,
                    right = 400,
                    bottom = 140,
                    rotationDegrees = 270,
                    dominantSpineRgb = pink,
                    imageWidth = 2000,
                    imageHeight = 1500
                ),
                OcrBlock(
                    text = "GÖLGE KARDEŞLİĞİ • Sabit SÜMER",
                    left = 100,
                    top = 142,
                    right = 480,
                    bottom = 182,
                    rotationDegrees = 270,
                    dominantSpineRgb = purple,
                    imageWidth = 2000,
                    imageHeight = 1500
                ),
                OcrBlock(
                    text = "BRIAN FREEMAN - HİPNOZ",
                    left = 100,
                    top = 184,
                    right = 460,
                    bottom = 224,
                    rotationDegrees = 270,
                    dominantSpineRgb = white,
                    imageWidth = 2000,
                    imageHeight = 1500
                ),
                // One thick book with two stacked lines on the SAME dark navy spine
                OcrBlock(
                    text = "İbni Sînâ",
                    left = 1200,
                    top = 600,
                    right = 1480,
                    bottom = 640,
                    rotationDegrees = 270,
                    dominantSpineRgb = navy,
                    imageWidth = 2000,
                    imageHeight = 1500
                ),
                OcrBlock(
                    text = "TIP KANUNU",
                    left = 1190,
                    top = 648,
                    right = 1500,
                    bottom = 690,
                    rotationDegrees = 270,
                    dominantSpineRgb = navy,
                    imageWidth = 2000,
                    imageHeight = 1500
                )
            )

        val candidates = SpineCandidateExtractor.extractCandidates(blocks)

        assertEquals(4, candidates.size)
        assertTrue(candidates.any { it.queryTitle.contains("İSLAM DİNİ") })

        val golge = candidates.first { it.queryTitle.contains("GÖLGE") }
        assertEquals("Sabit SÜMER", golge.authorHint)

        val hipnoz = candidates.first { it.queryTitle.contains("HİPNOZ") }
        assertEquals("BRIAN FREEMAN", hipnoz.authorHint)

        val tipKanunu = candidates.first { it.queryTitle.contains("TIP KANUNU") }
        assertEquals("İbni Sînâ", tipKanunu.authorHint)
    }

    @Test
    fun `never merges books from top shelf and bottom shelf that share rotated Y coordinate`() {
        val white = ColorSimilarity.rgb(235, 232, 228)
        val dark = ColorSimilarity.rgb(30, 30, 34)

        val blocks =
            listOf(
                // Top shelf (left side in 270° rotated image: x = 100..450)
                OcrBlock(
                    text = "BRIAN FREEMAN HİPNOZ",
                    left = 100,
                    top = 200,
                    right = 450,
                    bottom = 240,
                    rotationDegrees = 270,
                    dominantSpineRgb = white,
                    imageWidth = 2000,
                    imageHeight = 1500
                ),
                // Bottom shelf (right side in 270° rotated image: x = 1250..1750, SAME y = 200..240!)
                OcrBlock(
                    text = "bülent akyürek / yağmur getiren fırtına",
                    left = 1250,
                    top = 200,
                    right = 1750,
                    bottom = 240,
                    rotationDegrees = 270,
                    dominantSpineRgb = dark,
                    imageWidth = 2000,
                    imageHeight = 1500
                )
            )

        val candidates = SpineCandidateExtractor.extractCandidates(blocks)

        assertEquals(2, candidates.size)
        val yagmur = candidates.first { it.queryTitle.contains("yağmur", ignoreCase = true) }
        assertEquals("bülent akyürek", yagmur.authorHint)
        assertFalse(yagmur.queryTitle.contains("FREEMAN", ignoreCase = true))
    }

    @Test
    fun `suppresses upside-down gibberish from 90 degree rotation overlapping readable 270 degree spine`() {
        // Original upright rect: x in [0.60..0.70], y in [0.60..0.85]
        // At 270° (rw=2000, rh=1500): l = 1200, r = 1700, t = 450, b = 600
        // At 90°  (rw=2000, rh=1500): l = 300, r = 800, t = 900, b = 1050
        val readable270 =
            OcrBlock(
                text = "İbni Sînâ TIP KANUNU",
                left = 1200,
                top = 450,
                right = 1700,
                bottom = 600,
                rotationDegrees = 270,
                confidence = 0.92f,
                imageWidth = 2000,
                imageHeight = 1500
            )
        val upsideDown90 =
            OcrBlock(
                text = "RAYVLS CIETLC",
                left = 300,
                top = 900,
                right = 800,
                bottom = 1050,
                rotationDegrees = 90,
                confidence = 0.42f,
                imageWidth = 2000,
                imageHeight = 1500
            )

        val candidates = SpineCandidateExtractor.extractCandidates(listOf(readable270, upsideDown90))

        assertEquals(1, candidates.size)
        assertTrue(candidates.first().queryTitle.contains("TIP KANUNU"))
    }

    @Test
    fun `does not merge identical touching copies or offset similar-colored adjacent books`() {
        val black = ColorSimilarity.rgb(24, 24, 28)
        val peachA = ColorSimilarity.rgb(218, 168, 145)
        val peachB = ColorSimilarity.rgb(222, 130, 105)

        val blocks =
            listOf(
                // Two identical touching copies of the same black book
                OcrBlock(
                    text = "bülent akyürek / yağmur getiren fırtına",
                    left = 100,
                    top = 100,
                    right = 700,
                    bottom = 140,
                    rotationDegrees = 270,
                    dominantSpineRgb = black,
                    imageWidth = 2000,
                    imageHeight = 1500
                ),
                OcrBlock(
                    text = "bülent akyürek / yağmur getiren fırtına",
                    left = 100,
                    top = 144,
                    right = 700,
                    bottom = 184,
                    rotationDegrees = 270,
                    dominantSpineRgb = black,
                    imageWidth = 2000,
                    imageHeight = 1500
                ),
                // Two adjacent warm-toned books whose titles sit at different X positions
                OcrBlock(
                    text = "DAMGALI KADIN",
                    left = 150,
                    top = 400,
                    right = 450,
                    bottom = 440,
                    rotationDegrees = 270,
                    dominantSpineRgb = peachA,
                    imageWidth = 2000,
                    imageHeight = 1500
                ),
                OcrBlock(
                    text = "ÖMER HAYYAM",
                    left = 360,
                    top = 446,
                    right = 680,
                    bottom = 486,
                    rotationDegrees = 270,
                    dominantSpineRgb = peachB,
                    imageWidth = 2000,
                    imageHeight = 1500
                )
            )

        val candidates = SpineCandidateExtractor.extractCandidates(blocks)

        assertTrue(candidates.any { it.queryTitle == "DAMGALI KADIN" })
        assertTrue(candidates.any { it.queryTitle == "ÖMER HAYYAM" })
        val yagmur = candidates.first { it.queryTitle.contains("yağmur", ignoreCase = true) }
        assertEquals("yağmur getiren fırtına", yagmur.queryTitle)
    }

    @Test
    fun `deduplicates identical spine text detected across multiple rotations`() {
        val blocks =
            listOf(
                OcrBlock(text = "İnce Memed", rotationDegrees = 0),
                OcrBlock(text = "INCE MEMED", rotationDegrees = 270),
                OcrBlock(text = "ISBN 978-975-08-0714-5", rotationDegrees = 90)
            )

        val candidates = SpineCandidateExtractor.extractCandidates(blocks)

        assertEquals(2, candidates.size)
        assertTrue(candidates.any { it.isbn == "9789750807145" })
    }
}
